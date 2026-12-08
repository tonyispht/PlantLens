package com.plantlens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.View
import android.widget.ImageView
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {
    private val out = File("build/shots").apply { mkdirs() }
    // Drop any photo at src/test/resources/scene.jpg to use as the pretend camera view.
    private fun scene(): Bitmap = javaClass.getResourceAsStream("/scene.jpg")?.let { BitmapFactory.decodeStream(it) }
        ?: Bitmap.createBitmap(500, 667, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2E5B33.toInt()) }
    private fun label(sci: String, common: String, fam: String, order: String) =
        Label(1, sci, common, sci.split(" ")[0], fam, order)
    private val maple = label("Acer rubrum", "red maple", "Sapindaceae", "Sapindales")
    private val others = listOf(
        Guess(maple, 0.91f),
        Guess(label("Acer saccharinum", "silver maple", "Sapindaceae", "Sapindales"), 0.05f),
        Guess(label("Acer pensylvanicum", "striped maple", "Sapindaceae", "Sapindales"), 0.02f),
    )

    private fun save(b: Bitmap, name: String) = File(out, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun draw(v: View, w: Int, h: Int, name: String) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        save(b, name)
    }

    private fun screen(name: String, info: CardInfo, wDp: Int, hDp: Int, state: String = "No location · 0.4 s  ⚙", count: Long = 0) {
        val c = RuntimeEnvironment.getApplication()
        val camera = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(scene()) }
        val s = Screen(c, camera)
        s.insets(c.dp(36), c.dp(24))
        s.card.show(info)
        s.card.hold(if (state.startsWith("Held")) ResultCard.Hold.HELD else if (info.tone != Tone.NONE) ResultCard.Hold.OFFER else ResultCard.Hold.NONE)
        s.reticle.tint(Palette.of(info.tone))
        s.status.text = state
        if (count > 0) s.reticle.count(count, Countdown.LOOK_MS)
        s.thumbnail.setImageBitmap(scene())
        draw(s, c.dp(wDp), c.dp(hDp), name)
    }

    @Test @Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
    fun screens() {
        screen("live.png", card(Result(Level.SPECIES, 0.91f, "Red maple", others)), 412, 915)
        screen("hazard.png", CardInfo("LIKELY", Tone.FAIR, 62, "Spotted water hemlock", "Cicuta maculata",
            "Family Apiaceae  ·  Order Apiales", listOf(Alternative("Wild carrot", "Daucus carota", 21), Alternative("Elderberry", "Sambucus canadensis", 6)),
            "DEADLY IF EATEN · Spotted water hemlock", Origin.NATIVE), 412, 915)
        screen("smallhazard.png", CardInfo("NOT SURE", Tone.WEAK, null, "Not sure yet", "", "Try a single leaf, flower or the bark.",
            listOf(Alternative("Wild carrot", "Daucus carota", 31), Alternative("Poison hemlock", "Conium maculatum", 26), Alternative("Elderberry", "Sambucus canadensis", 6)),
            "DEADLY IF EATEN · could be Poison hemlock"), 360, 720)
        screen("both.png", CardInfo("LIKELY", Tone.FAIR, 62, "Japanese yew", "Taxus cuspidata",
            "Family Taxaceae  ·  Order Cupressales", listOf(Alternative("English yew", "Taxus baccata", 21), Alternative("Eastern hemlock", "Tsuga canadensis", 6)),
            "DEADLY IF EATEN · could be Japanese yew", Origin.INTRODUCED, "CAN KILL CATS & DOGS · could be Japanese yew"), 360, 720)
        screen("pet.png", card(Result(Level.SPECIES, 0.91f, "Red maple", others)).let {
            CardInfo(it.chip, it.tone, it.percent, "Golden pothos", "Epipremnum aureum", "Family Araceae  ·  Order Alismatales", it.others,
                pet = "TOXIC TO CATS & DOGS · Golden pothos") }, 360, 720)
        val app = RuntimeEnvironment.getApplication()
        save(composeShareCard(app, scene(), ShareFacts("Red maple", "Acer rubrum", "Sapindaceae", "CONFIDENT", Origin.NATIVE, null, null, "8 Dec 2026")), "card.png")
        save(composeShareCard(app, scene(), ShareFacts("Common foxglove with a very long second name", "Digitalis purpurea", "Plantaginaceae", "LIKELY", Origin.INVASIVE,
            "DEADLY IF EATEN · Common foxglove", "CAN KILL CATS & DOGS · could be Common foxglove", "8 Dec 2026")), "cardwarn.png")
        val spots = listOf(
            Spot("Eastern white pine", "Pinus strobus", "native", null, true),
            Spot("English ivy", "Hedera helix", "invasive", "\uD83D\uDC3E TOXIC TO CATS & DOGS", false),
            Spot("American holly", "Ilex opaca", "native", "\u26A0 POISONOUS IF EATEN", false),
        )
        val explore = ExploreScreen(app)
        explore.show(ExploreData(spots, spots, "", 4, 12, badges(emptyList(), { null }, 4)))
        for (t in ExploreScreen.Tab.entries) {
            explore.select(t)
            draw(explore, app.dp(360), app.dp(720), "explore_${t.name.lowercase()}.png")
        }
        screen("unsure.png", card(Result(Level.UNSURE, 0.3f, "", others.map { Guess(it.label, 0.3f) })), 412, 915)
        screen("small.png", card(Result(Level.GENUS, 0.7f, "Acer", others.map { Guess(it.label, 0.23f) })), 360, 720)
        screen("held.png", card(Result(Level.SPECIES, 0.91f, "Red maple", others)), 360, 720, "Held · tap card")
        screen("counting.png", lookingCard("DEADLY IF EATEN · could be Poison hemlock"), 360, 720, count = 1900)
        val c = RuntimeEnvironment.getApplication()
        val photo = composePhoto(c, Bitmap.createScaledBitmap(scene(), 1200, 1600, true),
            card(Result(Level.SPECIES, 0.91f, "Red maple", others)),
            "PlantLens  ·  8 Dec 2026, 11:30 AM\nAutomated ID. Never eat or touch a plant based on it.")
        save(photo, "photo.png")
        val r = Review(c)
        r.image.setImageBitmap(photo)
        r.saved.text = "Saved to Pictures/PlantLens"
        draw(r, c.dp(412), c.dp(855), "review.png")
        draw(ShareScreen(c), c.dp(412), c.dp(855), "share.png")
    }

    @Test @Config(sdk = [34])
    fun cropMapping() {
        // buffer already matching the view's shape: a straight scale
        assertArrayEquals(intArrayOf(50, 100, 300), squareInFrame(1000, 2000, 100f, 200f, 600f, 500, 1000))
        // 3:4 picture filling a tall view: the sides are off screen
        assertArrayEquals(intArrayOf(175, 100, 300), squareInFrame(500, 1000, 50f, 100f, 300f, 750, 1000))
    }

    private fun species(i: Int, p: Float = 0.7f) = Result(Level.SPECIES, p, others[i].label.sci, listOf(Guess(others[i].label, p)))
    private val nothing = Result(Level.NO_PLANT, 0f, "", emptyList())

    /** Counts panel changes for readings arriving every 600 ms. */
    private fun run(readings: List<Result>): List<String> {
        val steady = Steady()
        val changes = ArrayList<String>()
        readings.forEachIndexed { i, r -> steady.offer(r, i * 600L)?.let { changes.add(it.name) } }
        return changes
    }

    @Test @Config(sdk = [34])
    fun steadyIgnoresFlicker() {
        val a = species(0); val b = species(1)
        // alternating noise after a settled answer changes nothing
        assertEquals(listOf(a.name), run(listOf(a, a) + List(20) { if (it % 2 == 0) b else a }))
        // a single dropped frame or two does not blank the panel
        assertEquals(listOf(a.name), run(listOf(a, a, a, a, a, nothing, nothing, a, a, nothing, a, a)))
        // really moving to another plant does switch, and so does looking away
        assertEquals(listOf(a.name, b.name, ""), run(List(6) { a } + List(8) { b } + List(8) { nothing }))
    }

    @Test @Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
    fun journalScreen() {
        val c = RuntimeEnvironment.getApplication()
        val outlines = Outline.read(File("src/main/assets/map.bin").readBytes())
        val now = 1796755200000L
        val entries = listOf(
            Entry("content://x/1", "Red maple", "Acer rubrum", "CONFIDENT", null, now, 40.27, -76.88),
            Entry("content://x/2", "Eastern poison ivy", "Toxicodendron radicans", "LIKELY", "DO NOT TOUCH · Eastern poison ivy", now - 86400000, 40.9, -77.8),
            Entry("content://x/3", "White oak", "Quercus alba", "CONFIDENT", null, now - 172800000, 39.7, -75.9),
        )
        val j = JournalScreen(c) { outlines }
        j.show(entries, 40.3 to -76.9)
        draw(j, c.dp(412), c.dp(855), "journal_list.png")
        val m = MapPane(c) { outlines }
        draw(m, c.dp(412), c.dp(700), "journal_map.png")
        m.show(entries, 40.3 to -76.9)
        draw(m, c.dp(412), c.dp(700), "journal_map.png")
    }

    private val assets = File("src/main/assets")
    private fun lines() = File(assets, "labels.tsv").readLines()

    /** An embedding that points exactly at one species in the real index. */
    private fun vectorFor(sci: String): FloatArray {
        val row = lines().indexOfFirst { it.startsWith("1\t$sci\t") }
        check(row >= 0) { sci }
        val index = File(assets, "index.bin").readBytes()
        return FloatArray(768) { index[row * 768 + it] / 400.3408f }
    }

    @Test @Config(sdk = [34])
    fun everyListedNameExists() {
        val species = HashSet<String>(); val genera = HashSet<String>()
        for (l in lines()) l.split('\t').let { if (it[0] == "1") { species.add(it[1]); genera.add(it[3]) } }
        val missing = (HAZARDS.keys + INVASIVE).filter { if (' ' in it) it !in species else it !in genera }
        assertEquals(emptyList<String>(), missing)
    }

    @Test @Config(sdk = [34])
    fun hazardsAndRegions() {
        val id = Identifier(lines(), File(assets, "index.bin").readBytes())
        val regions = Regions(File(assets, "geo.bin").readBytes())
        val hemlock = id.identifyOnce(vectorFor("Cicuta maculata"))
        assertEquals(Danger.DEADLY, hemlock.hazard?.danger)
        assertEquals(Danger.SKIN, id.identifyOnce(vectorFor("Toxicodendron radicans")).hazard?.danger)
        assertEquals(null, id.identifyOnce(vectorFor("Acer rubrum")).hazard)
        id.local = regions.at(40.27, -76.88, 12, id.plants)!!      // Pennsylvania
        assertEquals(Origin.NATIVE, id.identifyOnce(vectorFor("Acer rubrum")).origin)
        assertEquals(Origin.INVASIVE, id.identifyOnce(vectorFor("Ailanthus altissima")).origin)
        assertEquals("Acer rubrum", id.identifyTogether(listOf(vectorFor("Acer rubrum"), vectorFor("Acer rubrum"))).top[0].label.sci)
        assertEquals(null, regions.at(-50.0, -130.0, 6, id.plants))   // open South Pacific
    }

    @Test @Config(sdk = [34])
    fun countdownBeforeNaming() {
        val maple = Result(Level.SPECIES, 0.91f, "Red maple", others)
        val oak = Result(Level.SPECIES, 0.9f, "White oak", others)
        val none = Result(Level.NO_PLANT, 0f, "", emptyList())
        val c = Countdown()
        assertEquals(Countdown.Phase.IDLE, c.offer(none, false, 0))
        assertEquals(Countdown.Phase.STARTED, c.offer(maple, false, 1000))
        assertEquals(3000L, c.remaining(1000))
        assertEquals(Countdown.Phase.COUNTING, c.offer(maple, false, 2500))
        assertEquals(Countdown.Phase.COUNTING, c.offer(none, false, 2900))      // one bad frame
        assertEquals(Countdown.Phase.FINISHED, c.offer(maple, false, 4100))
        assertEquals(Countdown.Phase.SETTLED, c.offer(maple, false, 4500))
        assertEquals(Countdown.Phase.SETTLED, c.offer(maple, true, 4900))       // a wobble, same plant
        assertEquals(Countdown.Phase.STARTED, c.offer(oak, true, 5300))         // moved to another
        assertEquals(Countdown.Phase.STARTED, c.offer(maple, true, 5700))       // moved again mid-count
        assertEquals(3000L, c.remaining(5700))
        assertEquals(Countdown.Phase.COUNTING, c.offer(none, false, 6100))
        assertEquals(Countdown.Phase.IDLE, c.offer(none, false, 6500))          // plant gone
        assertEquals(Countdown.Phase.STARTED, c.offer(maple, false, 6900))
    }

    @Test @Config(sdk = [34])
    fun updateReading() {
        assertTrue(Updater.newer("0.4", "0.3.1"))
        assertTrue(Updater.newer("v0.3.1", "0.3"))
        assertTrue(Updater.newer("0.10", "0.9"))
        assertFalse(Updater.newer("0.4", "0.4"))
        assertFalse(Updater.newer("0.4", "0.4.0"))
        val u = Updater.parse("""{"tag_name":"v9.1","assets":[{"name":"PlantLens.apk","size":12,
            "digest":"sha256:abc","browser_download_url":"https://example.com/PlantLens.apk"}]}""")!!
        assertEquals("9.1", u.version); assertEquals(12L, u.size); assertEquals("abc", u.sha256)
        assertNull(Updater.parse("""{"tag_name":"v9","assets":[]}"""))
    }

    @Test @Config(sdk = [34])
    fun updateDownloadResumesAndChecks() {
        val body = ByteArray(300_000) { (it * 31).toByte() }
        val ranges = mutableListOf<String?>()
        val server = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
        kotlin.concurrent.thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { socket ->
                    val head = socket.getInputStream().bufferedReader()
                    var range: String? = null
                    while (true) {
                        val line = head.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Range:", true)) range = line.substringAfter(':').trim()
                    }
                    ranges.add(range)
                    val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
                    val out = socket.getOutputStream()
                    val status = if (from > 0) "206 Partial Content" else "200 OK"
                    out.write("HTTP/1.1 $status\r\nContent-Length: ${body.size - from}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(body, from, body.size - from)
                    out.flush()
                }
            }
        }
        try {
            val dir = java.nio.file.Files.createTempDirectory("u").toFile()
            val sum = File(dir, "ref").apply { writeBytes(body) }.let { Updater.sha256(it) }
            val url = "http://127.0.0.1:${server.localPort}/a"
            val file = File(dir, "a.apk")
            var reads = 0
            assertFalse(Updater.download(Update("1", url, body.size.toLong(), sum), file, { ++reads > 1 }) {})
            val partial = file.length()
            assertTrue(partial in 1 until body.size)
            assertTrue(Updater.download(Update("1", url, body.size.toLong(), sum), file, { false }) {})
            assertEquals("bytes=$partial-", ranges.last())
            assertArrayEquals(body, file.readBytes())
            file.delete()
            val bad = runCatching { Updater.download(Update("1", url, body.size.toLong(), "00"), file, { false }) {} }
            assertTrue(bad.isFailure)
            assertFalse(file.exists())
        } finally {
            server.close()
        }
    }
}
