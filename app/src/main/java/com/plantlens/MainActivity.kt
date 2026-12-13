package com.plantlens

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var preview: PreviewView
    private lateinit var screen: Screen
    private lateinit var review: Review
    private lateinit var journalScreen: JournalScreen
    private lateinit var shareScreen: ShareScreen
    private lateinit var exploreScreen: ExploreScreen
    private lateinit var compareScreen: CompareScreen
    private lateinit var plantScreen: PlantScreen
    private lateinit var journal: Journal
    private lateinit var locator: Locator
    private lateinit var engine: Engine
    private lateinit var updates: UpdateFlow
    private var camera: LifecycleCameraController? = null

    private val worker = Executors.newSingleThreadExecutor()
    // These are only touched on the worker thread.
    private var identifier: Identifier? = null
    private var regions: Regions? = null
    private val steady = Steady()
    private val countdown = Countdown()
    private var warnings = 0
    private val input = FloatArray(3 * INPUT * INPUT)
    private var lastFlaw: Flaw? = null                  // worker thread only
    private var pages: Pak? = null                      // set once while loading, then only read
    private var photos: Pak? = null
    private var guesses: List<Guess> = emptyList()      // behind the card now on screen; main thread
    private var guessFlaw: Flaw? = null
    private var pending: Update? = null
    private val plantStack = ArrayList<Label>()         // pages opened from pages, for Back
    private val parts = ArrayList<Pair<FloatArray, Bitmap>>()   // several views of one plant

    @Volatile private var ready = false
    @Volatile private var held = false
    @Volatile private var capturing = false
    @Volatile private var covered = false       // review or journal is on top of the camera
    @Volatile private var testing = false
    @Volatile private var partCount = 0
    @Volatile private var shownInfo: CardInfo? = null
    @Volatile private var sensorDegrees = 90
    @Volatile private var tilt = 0              // how far the phone is turned from upright
    private var statusAt = 0L
    private var lastMs = 0L

    /** What the review screen is showing: a saved find, or a gallery result not yet saved. */
    private class Shown(
        val picture: Bitmap, var uri: Uri?, val info: CardInfo, val sci: String, val time: Long, val where: Pair<Double, Double>?,
        val live: Boolean = false,          // taken with the camera just now
        val plain: Bitmap? = null,          // the picture without the card, for sharing
        val guesses: List<Guess> = emptyList(),
        val flaw: Flaw? = null,             // why the picture was hard to read, if it was
        var raw: String? = null,
    )
    private var shown: Shown? = null

    private val outlines by lazy { Outline.read(assets.open("map.bin").use { it.readBytes() }) }

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = when {
            plantScreen.visibility == View.VISIBLE -> closePlant()
            compareScreen.visibility == View.VISIBLE -> closeCompare()
            shareScreen.visibility == View.VISIBLE -> closeShare()
            review.visibility == View.VISIBLE -> closeReview()
            exploreScreen.visibility == View.VISIBLE -> closeExplore()
            else -> closeJournal()
        }
    }

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else message("Camera needed", "Allow camera access in system settings.")
        locator.start()
        updateStatus()
    }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) identifyFromGallery(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        journal = Journal(this)
        engine = Engine(this)
        updates = UpdateFlow(this)
        updates.tidy()
        locator = Locator(this) {
            applyRegion()
            updateStatus()
            if (exploreScreen.visibility == View.VISIBLE) refreshExplore()
        }

        preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        screen = Screen(this, preview)
        review = Review(this).apply { visibility = View.GONE }
        journalScreen = JournalScreen(this) { outlines }.apply { visibility = View.GONE }
        shareScreen = ShareScreen(this).apply { visibility = View.GONE }
        exploreScreen = ExploreScreen(this).apply { visibility = View.GONE }
        compareScreen = CompareScreen(this).apply { visibility = View.GONE }
        plantScreen = PlantScreen(this).apply { visibility = View.GONE }
        val root = FrameLayout(this)
        for (v in listOf(screen, journalScreen, exploreScreen, review, compareScreen, plantScreen, shareScreen)) root.addView(v, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            screen.insets(bars.top, bars.bottom)
            review.setPadding(0, bars.top, 0, bars.bottom)
            journalScreen.setPadding(0, bars.top, 0, bars.bottom)
            exploreScreen.setPadding(0, bars.top, 0, bars.bottom)
            shareScreen.setPadding(dp(24), bars.top, dp(24), bars.bottom)
            compareScreen.setPadding(0, bars.top, 0, bars.bottom)
            plantScreen.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        // Back from the camera closes the app for real instead of leaving it waiting behind others.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finishAndRemoveTask()
        })
        onBackPressedDispatcher.addCallback(this, back)
        screens++
        screen.share.setOnClickListener { openShare() }
        shareScreen.close.setOnClickListener { closeShare() }
        shareScreen.send.setOnClickListener { sendLink() }

        enableButtons(false)
        screen.shutter.setOnClickListener { takePhoto(addOnly = false) }
        screen.addPart.setOnClickListener { takePhoto(addOnly = true) }
        screen.gallery.setOnClickListener {
            if (partCount > 0) clearParts()
            else pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        screen.journal.setOnClickListener { openJournal() }
        screen.explore.setOnClickListener { openExplore() }
        screen.compare.setOnClickListener { shownInfo?.let { openCompare(guesses, it, guessFlaw) } }
        compareScreen.close.setOnClickListener { closeCompare() }
        compareScreen.onOpen = { openPlant(it) }
        plantScreen.close.setOnClickListener { closePlant() }
        plantScreen.onOpen = { openPlant(it) }
        plantScreen.onMorePhotos = { fetchPhotos(it) }
        exploreScreen.onOpen = { openPlant(it) }
        screen.update.setOnClickListener { pending?.let { updates.offer(it) } }
        review.details.setOnClickListener { detailsFromReview() }
        review.retake.setOnClickListener { deleteOrDiscard(); if (journalScreen.visibility == View.VISIBLE) closeJournal() }
        exploreScreen.close.setOnClickListener { closeExplore() }
        screen.card.setOnClickListener {
            if (testing || partCount > 0 || (!held && !holdable(shownInfo))) return@setOnClickListener
            held = !held
            screen.card.hold(if (held) ResultCard.Hold.HELD else ResultCard.Hold.OFFER)
            updateStatus()
        }
        screen.status.setOnClickListener { showSettings() }
        screen.torch.visibility = View.INVISIBLE
        screen.torch.setOnClickListener { toggleTorch() }
        screen.thumbnail.visibility = View.INVISIBLE
        screen.thumbnail.setOnClickListener { journal.entries.firstOrNull()?.let { open(it) } }
        journalScreen.close.setOnClickListener { closeJournal() }
        journalScreen.coffee.setOnClickListener { support() }
        journalScreen.onOpen = { open(it) }
        review.done.setOnClickListener { closeReview() }
        review.share.setOnClickListener { shareOrSave() }
        review.delete.setOnClickListener { deleteOrDiscard() }

        updateStatus()
        refreshThumbnail()
        message("Loading plant model", "This takes a few seconds.")
        worker.execute { loadModel() }

        val wanted = arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            (locator.allowed || getPreferences(MODE_PRIVATE).getBoolean("asked", false))
        ) startCamera() else {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            askPermissions.launch(wanted)
        }
    }

    override fun onResume() {
        super.onResume()
        locator.start()
        updates.resumed()
        updates.quietCheck { found ->
            pending = found
            screen.update.text = "Version ${found.version} is ready  ·  tap to update"
            screen.update.visibility = View.VISIBLE
        }
    }

    override fun onPause() { super.onPause(); locator.stop() }

    /** Off screen means idle: the camera stops with the activity, and nothing else keeps going. */
    override fun onStop() {
        super.onStop()
        engine.cancelled = true
        updates.stopped()
        screen.reticle.stopCount()
        if (!worker.isShutdown) worker.execute { restart() }
        camera?.enableTorch(false)
        screen.torch.text = "Light"
        screen.torch.setTextColor(Palette.INK)
    }

    private fun openShare() {
        screen.reticle.stopCount()
        shareScreen.visibility = View.VISIBLE
        covered = true
        back.isEnabled = true
    }

    private fun closeShare() {
        shareScreen.visibility = View.GONE
        uncovered()
    }

    private fun sendLink() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "PlantLens identifies plants and trees with your camera, even offline: $DOWNLOAD_URL")
        }
        startActivity(Intent.createChooser(send, "Share PlantLens"))
    }

    private fun message(title: String, detail: String) {
        screen.compare.visibility = View.GONE
        screen.tip.visibility = View.GONE
        screen.card.hold(ResultCard.Hold.NONE)
        screen.card.show(CardInfo("PLANTLENS", Tone.NONE, null, title, "", detail, emptyList()))
    }

    /** Only a named plant is worth keeping on screen. */
    private fun holdable(info: CardInfo?) = info != null && info.tone != Tone.NONE

    private fun enableButtons(on: Boolean) {
        screen.shutter.isEnabled = on
        for (b in listOf(screen.addPart, screen.gallery, screen.explore)) { b.isEnabled = on; b.alpha = if (on) 1f else 0.4f }
    }

    private fun updateStatus() {
        screen.status.text = when {
            partCount > 0 -> "$partCount part${if (partCount > 1) "s" else ""} added"
            held -> "Held · tap card"
            else -> {
                val place = if (locator.position != null) "Local" else "No location"
                val speed = if (lastMs > 0) " · ${String.format(Locale.US, "%.1f", lastMs / 1000f)} s" else ""
                "$place$speed  ⚙"
            }
        }
        screen.addPart.text = if (partCount > 0) "+ Part ($partCount)" else "+ Add part"
        screen.gallery.text = if (partCount > 0) "Clear" else "Gallery"
    }

    private fun loadModel() {
        try {
            engine.load()
            val labels = assets.open("labels.tsv").bufferedReader().readLines()
            val index = assets.open("index.bin").use { it.readBytes() }
            identifier = Identifier(labels, index)
            regions = Regions(assets.open("geo.bin").use { it.readBytes() })
            pages = openPak("pages.pak")
            photos = openPak("photos.pak")
            ready = true
            runOnUiThread {
                applyRegion()
                enableButtons(true)
                message("Point at a plant", "Fill the frame with a leaf, flower, fruit or bark.")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "load failed", t)
            runOnUiThread { message("Could not load the model", t.toString()) }
        }
    }

    /** Reads single records straight out of the APK, so the plant pages take no memory until opened. */
    private fun openPak(name: String): Pak? = try {
        val fd = assets.openFd(name)
        val channel = fd.createInputStream().channel
        Pak { offset, length ->
            val b = java.nio.ByteBuffer.allocate(length)
            while (b.hasRemaining()) if (channel.read(b, fd.startOffset + offset + b.position()) < 0) break
            b.array()
        }
    } catch (e: java.io.IOException) {
        Log.e(TAG, "no $name", e)
        null
    }

    private fun month(time: Long = System.currentTimeMillis()) =
        Calendar.getInstance().apply { timeInMillis = time }.get(Calendar.MONTH) + 1

    private fun localFor(where: Pair<Double, Double>?, month: Int): Local? {
        val id = identifier ?: return null
        val r = regions ?: return null
        return where?.let { r.at(it.first, it.second, month, id.plants) }
    }

    private var regionKey = ""

    private fun applyRegion() {
        val where = locator.position
        val m = month()
        worker.execute {
            val key = where?.let { "${(it.first * 10).toInt()},${(it.second * 10).toInt()},$m" } ?: "none"
            if (identifier != null && key != regionKey) {
                regionKey = key
                identifier?.local = localFor(where, m)
            }
        }
    }

    private fun startCamera() {
        val controller = LifecycleCameraController(this)   // includes pinch-to-zoom and tap-to-focus
        fun sized(w: Int, h: Int) = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(ResolutionStrategy(Size(w, h), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
            .build()
        controller.previewResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
        controller.imageAnalysisResolutionSelector = sized(1280, 960)
        controller.imageCaptureResolutionSelector = sized(2400, 1800)
        controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS or CameraController.IMAGE_CAPTURE)
        controller.imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        controller.imageAnalysisOutputImageFormat = ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888
        controller.setImageAnalysisAnalyzer(worker) { analyze(it) }
        controller.bindToLifecycle(this)
        preview.controller = controller
        camera = controller
        controller.initializationFuture.addListener({
            val info = controller.cameraInfo ?: return@addListener
            sensorDegrees = info.getSensorRotationDegrees(Surface.ROTATION_0)
            if (info.hasFlashUnit()) screen.torch.visibility = View.VISIBLE
        }, mainExecutor)
    }

    private fun toggleTorch() {
        val controller = camera ?: return
        val on = controller.torchState.value != androidx.camera.core.TorchState.ON
        controller.enableTorch(on)
        screen.torch.text = if (on) "Light on" else "Light"
        screen.torch.setTextColor(if (on) Palette.SUN else Palette.INK)
    }

    /**
     * Cuts out the pixels under the on-screen square, turned upright for the model.
     * [frame] is the raw camera buffer; image.cropRect is the part the screen can show.
     */
    private fun underReticle(frame: Bitmap, image: ImageProxy): Bitmap {
        val visible = image.cropRect
        // Some phones hand over stills already rotated, so work from this image's own rotation.
        val toScreen = Matrix().apply { postRotate((image.imageInfo.rotationDegrees - tilt).toFloat()) }
        val upright = Bitmap.createBitmap(frame, visible.left, visible.top, visible.width(), visible.height(), toScreen, true)
        val box = screen.reticle.square
        val (x, y, side) = squareInFrame(screen.width, screen.height, box.left, box.top, box.width(), upright.width, upright.height)
        // If the phone is being held sideways, turn the square so the plant is the right way up.
        val extra = Matrix().apply { postRotate(tilt.toFloat()) }
        return Bitmap.createBitmap(upright, x, y, side, side, extra, true)
    }

    private fun embed(square: Bitmap): FloatArray {
        val side = square.width
        val pixels = IntArray(side * side)
        square.getPixels(pixels, 0, side, 0, 0, side, side)
        preprocess(pixels, side, input)
        return engine.embed(input)
    }

    private fun analyze(image: ImageProxy) {
        image.use {
            val id = identifier ?: return
            tilt = it.imageInfo.rotationDegrees - sensorDegrees
            if (!ready || held || capturing || covered || testing || partCount > 0 || screen.reticle.square.isEmpty) return
            try {
                val start = SystemClock.elapsedRealtime()
                val square = underReticle(it.toBitmap(), it)
                val found = flawOf(square)
                // One shaky frame is normal; say something only when it happens twice running.
                val tip = found?.takeIf { f -> f == lastFlaw }
                lastFlaw = found
                val reading = id.identify(embed(square))
                val phase = countdown.offer(reading, id.changed, start)
                var info: Pair<CardInfo, String>? = null
                when (phase) {
                    Countdown.Phase.STARTED, Countdown.Phase.COUNTING -> {
                        if (phase == Countdown.Phase.STARTED) { steady.reset(); warnings = 0 }
                        // Two warnings in a row are shown at once, without waiting for the count.
                        warnings = if (reading.hazard != null || reading.pet?.fact?.deadly == true) warnings + 1 else 0
                        if (phase == Countdown.Phase.STARTED || warnings == 2) {
                            val early = warnings >= 2
                            info = lookingCard(if (early) humanWarning(reading) else null, if (early) petWarning(reading) else null) to ""
                        }
                    }
                    Countdown.Phase.FINISHED -> steady.accept(reading, start).let { r -> info = card(r) to sciOf(r) }
                    else -> steady.offer(reading, start)?.let { r -> info = card(r) to sciOf(r) }
                }
                val now = SystemClock.elapsedRealtime()
                val ms = now - start
                val left = countdown.remaining(now)
                val counting = phase == Countdown.Phase.STARTED || phase == Countdown.Phase.COUNTING
                runOnUiThread {
                    if (!held && !capturing && !covered && !testing && partCount == 0) {
                        // The candidates behind "Compare" change only when the card does.
                        info?.let { i -> display(i.first, i.second); guesses = reading.top }
                        guessFlaw = tip
                        screen.tip.text = tip?.tip ?: ""
                        screen.tip.visibility = if (tip == null) View.GONE else View.VISIBLE
                        // The card cannot be held or printed until the count is over.
                        if (counting) { shownInfo = null; screen.reticle.count(left, Countdown.LOOK_MS) }
                        else screen.reticle.stopCount()
                        lastMs = ms
                        // The timing is refreshed only now and then, so it does not flicker.
                        if (now - statusAt > 5000) { statusAt = now; updateStatus() }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "analyze failed", t)
                runOnUiThread { message("Something went wrong", t.toString()) }
            }
        }
    }

    private fun flawOf(square: Bitmap): Flaw? {
        val pixels = IntArray(square.width * square.height)
        square.getPixels(pixels, 0, square.width, 0, 0, square.width, square.height)
        return flaw(pixels, square.width)
    }

    /** Forget what was in view, so the next plant is counted afresh. Worker thread. */
    private fun restart() {
        lastFlaw = null
        identifier?.reset()
        steady.reset()
        countdown.reset()
    }

    private var shownSci = ""

    private fun sciOf(r: Result) = if (r.level == Level.SPECIES) r.top[0].label.sci else ""

    private fun display(info: CardInfo, sci: String) {
        shownInfo = info
        shownSci = sci
        screen.card.show(info)
        screen.card.hold(if (holdable(info) && partCount == 0) ResultCard.Hold.OFFER else ResultCard.Hold.NONE)
        val plant = info.chip != "NO PLANT" && info.chip != "NOT A PLANT" && info.chip != "LOOKING"
        screen.compare.visibility = if (plant) View.VISIBLE else View.GONE
        screen.reticle.tint(
            if (info.hazard != null) Palette.DANGER else if (info.tone == Tone.NONE) Palette.INK else Palette.of(info.tone)
        )
    }

    private fun takePhoto(addOnly: Boolean) {
        val controller = camera ?: return
        if (capturing || !ready || testing) return
        if (addOnly && partCount >= MAX_PARTS - 1) {
            Toast.makeText(this, "That is enough parts. Press the shutter to finish.", Toast.LENGTH_SHORT).show()
            return
        }
        capturing = true
        screen.reticle.stopCount()
        val kept = if (held && partCount == 0 && !addOnly) shownInfo?.let { it to shownSci } else null
        val keptGuesses = guesses
        screen.tip.visibility = View.GONE
        val where = locator.position
        enableButtons(false)
        screen.status.text = "Taking photo"
        screen.flash.alpha = 0.8f
        screen.flash.animate().alpha(0f).setDuration(220).start()
        controller.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    runOnUiThread { screen.status.text = "Identifying photo" }
                    val id = identifier!!
                    val frame = image.toBitmap()
                    val square = underReticle(frame, image)
                    val turn = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
                    val photo = Bitmap.createBitmap(frame, 0, 0, frame.width, frame.height, turn, true)
                    when {
                        addOnly -> {
                            parts.add(embed(square) to Bitmap.createScaledBitmap(square, 360, 360, true))
                            val r = id.identifyTogether(parts.map { it.first })
                            val count = parts.size
                            runOnUiThread {
                                partCount = count
                                held = false
                                guesses = r.top
                                guessFlaw = null
                                display(card(r), sciOf(r))
                                finishedCapture()
                            }
                        }
                        kept != null -> runOnUiThread { finishPhoto(photo, photo, kept.first, kept.second, where, 1, keptGuesses, null) }
                        else -> {
                            // The still is identified on its own, so the printed details match the picture.
                            val embedding = embed(square)
                            val views = parts.size + 1
                            val r = if (parts.isEmpty()) id.identifyOnce(embedding)
                            else id.identifyTogether(parts.map { it.first } + embedding)
                            val picture = if (parts.isEmpty()) photo else withInsets(photo, parts.map { it.second })
                            val trouble = retakeReason(square, r)
                            runOnUiThread { finishPhoto(picture, photo, card(r), sciOf(r), where, views, r.top, trouble) }
                        }
                    }
                } catch (t: Throwable) {
                    failed(t)
                } finally {
                    image.close()
                }
            }

            override fun onError(exception: ImageCaptureException) = failed(exception)
        })
    }

    /** Small squares of the earlier views along the bottom of the final photo. */
    private fun withInsets(photo: Bitmap, earlier: List<Bitmap>): Bitmap {
        val out = photo.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val side = minOf(out.width, out.height) / 4
        val gap = side / 12
        val border = Paint().apply { color = Palette.INK }
        earlier.forEachIndexed { i, b ->
            val x = gap + i * (side + gap)
            val y = out.height - side - gap
            canvas.drawRect(x - 4f, y - 4f, x + side + 4f, y + side + 4f, border)
            canvas.drawBitmap(b, null, Rect(x, y, x + side, y + side), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    private fun clearParts() {
        worker.execute { parts.clear(); restart() }
        partCount = 0
        shownInfo = null
        updateStatus()
        message("Point at a plant", "Parts cleared.")
        screen.reticle.tint(Palette.INK)
    }

    private fun compose(photo: Bitmap, info: CardInfo, time: Long, views: Int): Bitmap {
        val footer = "PlantLens  ·  ${SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US).format(Date(time))}" +
            (if (views > 1) "  ·  $views views" else "") + "\nAutomated ID. Never eat or touch a plant based on it."
        return composePhoto(this, photo, info, footer)
    }

    /** A retake is only worth suggesting when the answer is shaky, or the picture is plainly poor. */
    private fun retakeReason(square: Bitmap, r: Result): Flaw? {
        val found = flawOf(square) ?: return null
        return found.takeIf { found != Flaw.SMALL || r.level != Level.SPECIES || r.prob < 0.8f }
    }

    private fun finishPhoto(
        photo: Bitmap, plain: Bitmap, info: CardInfo, sci: String, where: Pair<Double, Double>?, views: Int,
        top: List<Guess>, trouble: Flaw?,
    ) {
        try {
            val time = System.currentTimeMillis()
            val find = Shown(compose(photo, info, time, views), null, info, sci, time, where, live = true, plain = plain,
                guesses = top, flaw = trouble)
            worker.execute { parts.clear(); restart() }
            if (partCount > 0) { partCount = 0; shownInfo = null }
            keep(find) { finishedCapture(); openReview(find) }
        } catch (t: Throwable) {
            failed(t)
        }
    }

    /** Writes the picture to the gallery and adds it to the journal. */
    private fun keep(find: Shown, then: () -> Unit) {
        worker.execute {
            try {
                val uri = save(find.picture, find.info, Date(find.time))
                val raw = find.plain?.let { keepPlain(it) }
                runOnUiThread {
                    find.uri = uri
                    find.raw = raw
                    val before = achievements()
                    journal.add(Entry(uri.toString(), find.info.title, find.sci, find.info.chip, find.info.hazard,
                        find.time, find.where?.first, find.where?.second,
                        pet = find.info.pet, origin = find.info.origin, live = find.live, raw = raw))
                    celebrate(before)
                    refreshThumbnail()
                    then()
                }
            } catch (t: Throwable) {
                failed(t)
            }
        }
    }

    private fun save(picture: Bitmap, info: CardInfo, time: Date): Uri {
        val name = info.title.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').take(40)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(time)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "PlantLens_${stamp}_$name.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PlantLens")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("could not create the picture file")
        try {
            contentResolver.openOutputStream(uri)!!.use { check(picture.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
            contentResolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) {
            contentResolver.delete(uri, null, null)
            throw t
        }
        return uri
    }

    private fun identifyFromGallery(source: Uri) {
        if (!ready || testing) return
        capturing = true
        enableButtons(false)
        screen.status.text = "Identifying photo"
        val here = locator.position
        worker.execute {
            try {
                val photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, source)) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > 2400) d.setTargetSize(info.size.width * 2400 / longest, info.size.height * 2400 / longest)
                }.copy(Bitmap.Config.ARGB_8888, false)
                // Use the photo's own date and place when it still carries them.
                var taken = System.currentTimeMillis()
                var where = here
                try {
                    contentResolver.openInputStream(source)?.use { stream ->
                        val exif = ExifInterface(stream)
                        val spot = FloatArray(2)
                        @Suppress("DEPRECATION")
                        if (exif.getLatLong(spot)) where = spot[0].toDouble() to spot[1].toDouble()
                        exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let {
                            taken = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(it)?.time ?: taken
                        }
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "no photo details: $e")
                }
                val id = identifier!!
                val side = minOf(photo.width, photo.height)
                val square = Bitmap.createBitmap(photo, (photo.width - side) / 2, (photo.height - side) / 2, side, side)
                val usual = id.local
                id.local = localFor(where, month(taken))
                val r = try { id.identifyOnce(embed(square)) } finally { id.local = usual }
                val info = card(r)
                val trouble = retakeReason(square, r)
                runOnUiThread {
                    try {
                        val find = Shown(compose(photo, info, taken, 1), null, info, sciOf(r), taken, where, plain = photo,
                            guesses = r.top, flaw = trouble)
                        finishedCapture()
                        openReview(find)
                    } catch (t: Throwable) {
                        failed(t)
                    }
                }
            } catch (t: Throwable) {
                failed(t)
            }
        }
    }

    private fun finishedCapture() {
        capturing = false
        enableButtons(true)
        updateStatus()
    }

    private fun failed(t: Throwable) {
        Log.e(TAG, "photo failed", t)
        runOnUiThread {
            finishedCapture()
            Toast.makeText(this, "Photo failed: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshThumbnail() {
        val newest = journal.entries.firstOrNull()
        screen.thumbnail.visibility = View.INVISIBLE
        if (newest == null || worker.isShutdown) return
        worker.execute {
            val b = try { contentResolver.loadThumbnail(Uri.parse(newest.uri), Size(200, 200), null) } catch (e: Exception) { null }
            runOnUiThread {
                if (b != null) { screen.thumbnail.setImageBitmap(b); screen.thumbnail.visibility = View.VISIBLE }
            }
        }
    }

    private fun openJournal() {
        screen.reticle.stopCount()
        journalScreen.show(journal.entries, locator.position)
        journalScreen.visibility = View.VISIBLE
        covered = true
        back.isEnabled = true
    }

    private fun closeJournal() {
        journalScreen.visibility = View.GONE
        uncovered()
    }

    private fun openExplore() {
        screen.reticle.stopCount()
        exploreScreen.select(ExploreScreen.Tab.NEARBY)
        exploreScreen.visibility = View.VISIBLE
        covered = true
        back.isEnabled = true
        refreshExplore()
    }

    private fun closeExplore() {
        exploreScreen.visibility = View.GONE
        uncovered()
    }

    private fun today() = LocalDate.now().toEpochDay()

    /** Today's missions are picked once and kept, so they do not shift as you walk about or collect. */
    private fun missions(): List<Label> {
        val id = identifier ?: return emptyList()
        val prefs = getPreferences(MODE_PRIVATE)
        val kept = prefs.getString("missions", "")!!.split("|")
        if (kept.size > 1 && kept[0] == today().toString()) return kept.drop(1).mapNotNull { id.find(it) }
        // Also picked at the first find of the day, so it counts even if Explore has not been opened.
        val picked = pickMissions(around(), journal.entries.map { it.sci }.toSet(), today())
        if (picked.isNotEmpty()) {
            prefs.edit().putString("missions", (listOf(today().toString()) + picked.map { it.sci }).joinToString("|")).apply()
        }
        return picked
    }

    /** The commonest plants here at this time of year; empty without a location. */
    private fun around(): List<Label> {
        val id = identifier ?: return emptyList()
        val (lat, lng) = locator.position ?: return emptyList()
        return regions?.nearby(lat, lng, month())?.take(NEARBY)?.map { id.label(it) } ?: emptyList()
    }

    private fun missionDays(): Set<Long> =
        getPreferences(MODE_PRIVATE).getStringSet("missionDays", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()

    private fun bestStreak(days: Set<Long>) = days.maxOfOrNull { streak(days, it) } ?: 0

    private fun refreshExplore() {
        val id = identifier
        val r = regions
        val where = locator.position
        val now = month()
        // The region tables are read only here and on the worker, and never change once loaded.
        val indices = if (id != null && r != null && where != null) r.nearby(where.first, where.second, now) else null
        val around = around()
        val local = if (indices != null) r!!.at(where!!.first, where.second, now, id!!.plants) else null
        val note = when {
            id == null -> "Still loading the plant list."
            !locator.enabled || !locator.allowed -> "Turn on location (the pill at the top right of the camera) to see what is around you. It stays on your phone."
            where == null -> "Waiting for a location fix. Try near a window or outdoors."
            else -> "No records for this spot yet."
        }
        val mine = journal.entries.map { it.sci }.toSet()
        val zone = ZoneId.systemDefault()
        fun spot(l: Label, done: Boolean): Spot {
            val i = indices?.firstOrNull { id!!.label(it).sci == l.sci }
            val origin = when (i?.let { local?.status?.get(it)?.toInt() }) {
                1 -> "native"
                2 -> if (l.sci in INVASIVE) "invasive" else "introduced"
                else -> ""
            }
            val alerts = listOfNotNull(
                (HAZARDS[l.sci] ?: HAZARDS[l.genus])?.let { "\u26A0 ${it.banner}" },
                (PET_HAZARDS[l.sci] ?: PET_HAZARDS[l.genus])?.let { "\uD83D\uDC3E ${it.banner}" },
            )
            val bloom = try { pages?.let { readPage(it, id!!.indexOf(l)) }?.bloom } catch (e: Exception) { null }
            val blooming = now in bloomMonths(bloom)
            return Spot(l.title, l.sci, listOf(origin, if (blooming) "in bloom" else "").filter { it.isNotEmpty() }.joinToString("  ·  "),
                alerts.joinToString("   ").ifEmpty { null }, done, picture(l, 3), blooming, l.genus in TREES, l)
        }
        val todays = missions().map { spot(it, missionDone(it.sci, journal.entries, today(), zone)) }
        val days = missionDays()
        exploreScreen.show(ExploreData(
            todays, around.map { spot(it, it.sci in mine) }, note,
            streak(days, today()), mine.count { it.isNotEmpty() },
            badges(journal.entries, { identifier?.find(it) }, bestStreak(days)),
        ))
    }

    /** What has been earned so far, to tell what a new find adds. */
    private fun achievements(): Set<String> {
        val days = missionDays()
        val zone = ZoneId.systemDefault()
        val done = missions().filter { missionDone(it.sci, journal.entries, today(), zone) }
        val earned = badges(journal.entries, { identifier?.find(it) }, bestStreak(days)).filter { it.earned }
        return (done.map { "Mission done: ${it.title}" } + earned.map { "Badge earned: ${it.title}" }).toSet()
    }

    private fun celebrate(before: Set<String>) {
        val zone = ZoneId.systemDefault()
        // Remember the day, so the streak survives even if the photo is later deleted.
        if (missions().any { missionDone(it.sci, journal.entries, today(), zone) }) {
            val days = missionDays() + today()
            getPreferences(MODE_PRIVATE).edit().putStringSet("missionDays", days.map { it.toString() }.toSet()).apply()
        }
        val new = achievements() - before
        if (new.isNotEmpty()) Toast.makeText(this, new.joinToString("\n"), Toast.LENGTH_LONG).show()
    }

    private fun open(e: Entry) {
        worker.execute {
            val picture = try {
                contentResolver.openInputStream(Uri.parse(e.uri))?.use { BitmapFactory.decodeStream(it) }
            } catch (x: Exception) { null }
            runOnUiThread {
                if (picture == null) {
                    Toast.makeText(this, "That photo is gone, so it was removed from the journal.", Toast.LENGTH_LONG).show()
                    forget(e.uri)
                    refreshThumbnail()
                    if (journalScreen.visibility == View.VISIBLE) journalScreen.show(journal.entries, locator.position)
                } else {
                    val info = CardInfo(e.chip, Tone.NONE, null, e.title, e.sci, "", emptyList(), e.hazard, e.origin, e.pet)
                    openReview(Shown(picture, Uri.parse(e.uri), info, e.sci, e.time, e.lat?.let { it to e.lng!! }, raw = e.raw))
                }
            }
        }
    }

    private fun openReview(find: Shown) {
        screen.reticle.stopCount()
        shown = find
        review.show(find.picture, find.uri != null)
        review.advise(find.flaw)
        review.details.visibility = if (find.guesses.isEmpty() && identifier?.find(find.sci) == null) View.GONE else View.VISIBLE
        review.visibility = View.VISIBLE
        covered = true
        back.isEnabled = true
    }

    private fun closeReview() {
        review.visibility = View.GONE
        shown = null
        if (journalScreen.visibility == View.VISIBLE) journalScreen.show(journal.entries, locator.position)
        else closedOverlay()
    }

    /** The first reference photo of a plant, shrunk for lists. */
    private fun picture(label: Label?, small: Int = 1): Bitmap? {
        val i = label?.let { identifier?.indexOf(it) } ?: return null
        val first = photos?.let { readPhotos(it, i).firstOrNull() } ?: return null
        return BitmapFactory.decodeByteArray(first.jpeg, 0, first.jpeg.size, BitmapFactory.Options().apply { inSampleSize = small })
    }

    private fun warned(twins: List<Twin>): List<Warned> {
        val id = identifier ?: return emptyList()
        return twins.take(4).map { t ->
            // Show the twin by its first listed species that the app has a photo of.
            val others = t.other.names.flatMap { name -> if (' ' in name) listOfNotNull(id.find(name)) else id.inGenus(name, 40) }
            val pictured = others.firstOrNull { l -> photos?.has(id.indexOf(l)) == true } ?: others.firstOrNull()
            Warned(t, picture(pictured, 2), pictured)
        }
    }

    private fun openCompare(top: List<Guess>, info: CardInfo, trouble: Flaw?) {
        if (top.isEmpty()) return
        screen.reticle.stopCount()
        val verdict = when (info.tone) {
            Tone.GOOD -> "Confident match. Still check it against the features below."
            Tone.FAIR -> "Likely, not certain. Compare before you rely on it."
            else -> "Not sure. Compare the candidates, or retake a leaf, flower or fruit up close."
        }
        compareScreen.show(CompareData(verdict, info.tone, trouble,
            top.map { Candidate(it.label, (it.prob * 100).toInt(), picture(it.label, 2)) },
            warned(lookAlikes(top.filterIndexed { i, g -> i == 0 || g.prob >= 0.08f }.map { it.label.sci }))))
        compareScreen.visibility = View.VISIBLE
        covered = true
        back.isEnabled = true
    }

    private fun closeCompare() {
        compareScreen.visibility = View.GONE
        closedOverlay()
    }

    private fun openPlant(label: Label) {
        screen.reticle.stopCount()
        if (plantScreen.visibility != View.VISIBLE) plantStack.clear()
        if (plantStack.lastOrNull()?.sci != label.sci) plantStack.add(label)
        showPlant(label)
        plantScreen.visibility = View.VISIBLE
        covered = true
        back.isEnabled = true
    }

    private fun closePlant() {
        plantStack.removeLastOrNull()
        val previous = plantStack.lastOrNull()
        if (previous != null) showPlant(previous)
        else { plantScreen.visibility = View.GONE; closedOverlay() }
    }

    /** Back to whatever is underneath; the camera only carries on if nothing else is open. */
    private fun closedOverlay() {
        val open = listOf(compareScreen, review, journalScreen, exploreScreen).any { it.visibility == View.VISIBLE }
        if (!open) uncovered()
    }

    private fun showPlant(label: Label, online: List<Pair<Bitmap, String>> = emptyList(), status: String? = null) {
        val id = identifier ?: return
        val i = id.indexOf(label)
        val page = try { pages?.let { readPage(it, i) } } catch (e: Exception) { Log.e(TAG, "bad page", e); null }
        val built = photos?.let { pak -> readPhotos(pak, i).mapNotNull { p ->
            BitmapFactory.decodeByteArray(p.jpeg, 0, p.jpeg.size)?.let { it to p.credit } } } ?: emptyList()
        val origin = originAt(i, label, localFor(locator.position, month()))
        plantScreen.show(PlantData(label, page, built.ifEmpty { online }, origin,
            warned(lookAlikes(listOf(label.sci))), month(), status))
    }

    private fun originAt(i: Int, label: Label, local: Local?) = when (local?.status?.get(i)?.toInt()) {
        1 -> Origin.NATIVE
        2 -> if (label.sci in INVASIVE) Origin.INVASIVE else Origin.INTRODUCED
        else -> Origin.UNKNOWN
    }

    /** Only on request: photos for a plant that has none built in. */
    private fun fetchPhotos(label: Label) {
        showPlant(label, status = "Fetching photos…")
        Thread {
            val got = runCatching {
                OnlinePhotos.find(label.sci).mapNotNull { (url, credit) ->
                    val bytes = OnlinePhotos.get(url)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { it to credit }
                }
            }
            runOnUiThread {
                if (isDestroyed || plantScreen.visibility != View.VISIBLE || plantScreen.shownSci != label.sci) return@runOnUiThread
                val pictures = got.getOrNull().orEmpty()
                val status = when {
                    got.isFailure -> "Could not fetch photos. Are you online?"
                    pictures.isEmpty() -> "No openly licensed photos were found."
                    else -> null
                }
                showPlant(label, pictures, status)
            }
        }.start()
    }

    private fun detailsFromReview() {
        val find = shown ?: return
        if (find.guesses.isNotEmpty()) openCompare(find.guesses, find.info, find.flaw)
        else identifier?.find(find.sci)?.let { openPlant(it) }
    }

    private fun uncovered() {
        covered = false
        back.isEnabled = false
        worker.execute { restart() }
    }

    private fun shareOrSave() {
        val find = shown ?: return
        val uri = find.uri
        if (uri == null) {
            review.share.isEnabled = false
            keep(find) { if (shown === find) openReview(find) }
            return
        }
        review.share.isEnabled = false
        val facts = ShareFacts(
            find.info.title, find.sci, identifier?.find(find.sci)?.family ?: "", find.info.chip, find.info.origin,
            find.info.hazard, find.info.pet, SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(find.time)),
        )
        worker.execute {
            // Finds saved by older versions have no plain copy, so their saved photo is sent as it is.
            val picture = try {
                find.raw?.let { BitmapFactory.decodeFile(File(plainDir, it).path) }?.let { plain ->
                    val folder = File(cacheDir, "shares").apply { deleteRecursively(); mkdirs() }
                    val file = File(folder, "PlantLens_${System.currentTimeMillis()}.jpg")
                    file.outputStream().use { composeShareCard(this, plain, facts).compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    FileProvider.getUriForFile(this, "$packageName.files", file)
                } ?: uri
            } catch (t: Throwable) {
                Log.e(TAG, "share card failed", t)
                uri
            }
            runOnUiThread {
                review.share.isEnabled = true
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, picture)
                    clipData = ClipData.newRawUri(null, picture)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (!isFinishing && !isDestroyed) startActivity(Intent.createChooser(send, "Share photo"))
            }
        }
    }

    private val plainDir by lazy { File(filesDir, "plain") }

    /** A smaller private copy of the picture, without the card, to build share cards from. */
    private fun keepPlain(photo: Bitmap): String? = try {
        val scale = minOf(1f, 1600f / maxOf(photo.width, photo.height))
        val small = Bitmap.createScaledBitmap(photo, (photo.width * scale).toInt(), (photo.height * scale).toInt(), true)
        plainDir.mkdirs()
        val name = "${System.currentTimeMillis()}.jpg"
        File(plainDir, name).outputStream().use { check(small.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
        name
    } catch (e: Exception) {
        Log.e(TAG, "no plain copy", e)
        null
    }

    private fun forget(uri: String) {
        journal.entries.firstOrNull { it.uri == uri }?.raw?.let { File(plainDir, it).delete() }
        journal.remove(uri)
    }

    private fun deleteOrDiscard() {
        val find = shown ?: return
        val uri = find.uri
        if (uri != null) {
            try {
                contentResolver.delete(uri, null, null)
            } catch (e: SecurityException) {
                Toast.makeText(this, "Removed from the journal. Delete the file in your gallery app.", Toast.LENGTH_LONG).show()
            }
            forget(uri.toString())
            refreshThumbnail()
        }
        closeReview()
    }

    private fun showSettings() {
        if (testing || !ready || capturing) return
        val where = locator.position
        val place = when {
            !locator.enabled -> "Location: off"
            !locator.allowed -> "Location: permission not granted"
            where == null -> "Location: waiting for a first fix"
            else -> String.format(Locale.US, "Location: %.2f, %.2f", where.first, where.second)
        }
        val items = arrayOf(
            if (locator.enabled) "Stop using my location" else "Use my location",
            "Run speed test (about a minute)",
            "Check for updates (needs internet)",
            "\u2615 Buy me a coffee (opens your browser)",
            if (updates.automatic) "Stop checking for updates on open" else "Check for updates when the app opens",
        )
        AlertDialog.Builder(this)
            .setTitle("$place\nRunning on: ${engine.backend.name}\nVersion ${packageManager.getPackageInfo(packageName, 0).versionName}")
            .setItems(items) { _, which ->
                if (which == 0) {
                    if (locator.enabled) locator.enabled = false
                    else {
                        locator.enabled = true
                        if (!locator.allowed) askPermissions.launch(arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                    applyRegion()
                    updateStatus()
                } else if (which == 1) speedTest() else if (which == 2) updates.check() else if (which == 3) support()
                else updates.automatic = !updates.automatic
            }
            .show()
    }

    /** Hands the link to the browser. */
    private fun support() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_URL)))
        } catch (e: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No browser found. Visit $SUPPORT_URL", Toast.LENGTH_LONG).show()
        }
    }

    private fun speedTest() {
        // The test takes over the card, so let go of any held result or collected parts first.
        if (partCount > 0) clearParts()
        held = false
        shownInfo = null
        screen.reticle.tint(Palette.INK)
        screen.reticle.stopCount()
        updateStatus()
        testing = true
        engine.cancelled = false
        enableButtons(false)
        message("Testing speed", "Keep the app open.")
        worker.execute {
            val report = try {
                engine.speedTest { name -> runOnUiThread { message("Testing speed", name) } }
            } catch (t: Throwable) {
                Log.e(TAG, "speed test failed", t)
                "The test failed: ${t.message}"
            }
            restart()
            runOnUiThread {
                testing = false
                enableButtons(true)
                message("Point at a plant", "Speed test finished.")
                if (!isFinishing && !isDestroyed) AlertDialog.Builder(this).setTitle("Speed test").setMessage(report)
                    .setPositiveButton("OK", null).show()
            }
        }
    }

    override fun onDestroy() {
        screens--
        val closing = isFinishing
        engine.cancelled = true
        // Queued after any photo still being saved. Then the process ends, freeing the model.
        worker.execute {
            ready = false
            engine.close()
            if (closing) Handler(Looper.getMainLooper()).post { if (screens == 0) Process.killProcess(Process.myPid()) }
        }
        worker.shutdown()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "PlantLens"
        const val MAX_PARTS = 4
        const val NEARBY = 60
        const val SUPPORT_URL = "https://buymeacoffee.com/Tonyispht"
        const val DOWNLOAD_URL = "https://github.com/tonyispht/PlantLens/releases/latest/download/PlantLens.apk"
        var screens = 0    // live screens, main thread only
    }
}
