package com.plantlens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.RandomAccessFile

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class FeatureTest {
    private val assets = File("src/main/assets")
    private val id by lazy { Identifier(File(assets, "labels.tsv").readLines(), File(assets, "index.bin").readBytes()) }
    private fun pak(name: String): Pak {
        val f = RandomAccessFile(File(assets, name), "r")
        return Pak { at, n -> ByteArray(n).also { f.seek(at); f.readFully(it) } }
    }
    private val pages by lazy { pak("pages.pak") }
    private val photos by lazy { pak("photos.pak") }
    private fun label(sci: String) = id.find(sci)!!

    @Test fun twinsAreFlaggedFromTheSafeSide() {
        fun first(vararg sci: String) = lookAlikes(sci.toList()).first()
        assertEquals("Water hemlock", first("Daucus carota").other.common)
        assertEquals(listOf("Water hemlock", "Poison hemlock"), lookAlikes(listOf("Daucus carota")).map { it.other.common })
        assertEquals("LOOK-ALIKE · Poison ivy or oak (burns or blisters skin)", first("Parthenocissus quinquefolia").banner)
        assertTrue(first("Toxicodendron radicans").seenIsDangerous)
        assertEquals("Canada moonseed", first("Vitis riparia").other.common)
        assertTrue(lookAlikes(listOf("Quercus alba")).isEmpty())
        // the card carries it even though the dangerous plant is nowhere among the guesses
        val carrot = Result(Level.SPECIES, 0.95f, "Wild carrot", listOf(Guess(label("Daucus carota"), 0.95f)))
        assertNull(carrot.hazard)
        assertEquals("LOOK-ALIKE · Water hemlock (deadly)", card(carrot).twin)
        // a weak second guess is not worth an alarm; a real contender is
        val oak = Guess(label("Quercus alba"), 0.9f)
        assertNull(card(Result(Level.SPECIES, 0.9f, "White oak", listOf(oak, Guess(label("Daucus carota"), 0.03f)))).twin)
        assertNotNull(card(Result(Level.SPECIES, 0.6f, "White oak", listOf(oak, Guess(label("Daucus carota"), 0.3f)))).twin)
    }

    @Test fun everyListedLookAlikeExists() {
        val species = HashSet<String>(); val genera = HashSet<String>()
        for (l in File(assets, "labels.tsv").readLines()) l.split('\t').let { if (it[0] == "1") { species.add(it[1]); genera.add(it[3]) } }
        val missing = LOOK_ALIKES.flatMap { it.plant.names + it.twin.names }.filter { if (' ' in it) it !in species else it !in genera }
        assertEquals(emptyList<String>(), missing)
    }

    private fun square(n: Int, color: (Int, Int) -> Int) = IntArray(n * n) { val g = color(it % n, it / n); -0x1000000 or (g shl 16) or (g shl 8) or g }

    @Test fun poorPicturesAreNoticed() {
        val random = java.util.Random(1)
        val noise = IntArray(400 * 400) { 60 + random.nextInt(140) }
        assertNull(flaw(square(400) { x, y -> noise[y * 400 + x] }, 400))
        assertEquals(Flaw.DARK, flaw(square(400) { x, y -> noise[y * 400 + x] / 6 }, 400))
        assertEquals(Flaw.BLURRY, flaw(square(400) { x, y -> 90 + (x + y) / 10 }, 400))
        assertEquals(Flaw.SMALL, flaw(square(400) { x, y -> if (x in 150..250 && y in 150..250) noise[y * 400 + x] else 120 }, 400))
    }

    @Test fun monthsReadNaturally() {
        assertEquals("Apr to Jun", monthRange(listOf(4, 5, 6)))
        assertEquals("Nov to Feb", monthRange(listOf(1, 2, 11, 12)))
        assertEquals("Mar, Sep to Oct", monthRange(listOf(3, 9, 10)))
        assertEquals("All year", monthRange((1..12).toList()))
        assertEquals(listOf(5, 6), bloomMonths(IntArray(12) { if (it == 4) 100 else if (it == 5) 40 else 1 }))
        assertTrue(bloomMonths(IntArray(12) { 1 }).isEmpty())
    }

    @Test fun bundledPagesAreThere() {
        for (sci in listOf("Daucus carota", "Cicuta maculata", "Toxicodendron radicans", "Acer rubrum", "Asclepias syriaca")) {
            val i = id.indexOf(label(sci))
            val p = readPage(pages, i)!!
            assertTrue(sci, p.summary.length > 100 && !p.ofGenus)
            assertTrue(sci, bloomMonths(p.bloom).isNotEmpty())
            assertTrue(sci, readPhotos(photos, i).size >= 2)
        }
        assertTrue(pages.size > 9000)
    }

    @Test fun releaseNotesSurviveBeingRemembered() {
        val u = Updater.parse(Updater.describe(Update("9.9", "https://example.com/PlantLens.apk", 5, "ab", "- one\n- two")))!!
        assertEquals("9.9", u.version); assertEquals("- one\n- two", u.notes); assertEquals("ab", u.sha256)
        assertEquals("", Updater.parse("""{"tag_name":"v1","body":null,"assets":[{"name":"PlantLens.apk","size":1,"browser_download_url":"https://x/PlantLens.apk"}]}""")!!.notes)
    }

    @Test fun onlinePhotosKeepOnlyOpenLicences() {
        val got = OnlinePhotos.parse("""{"results":[{"taxon_photos":[
            {"photo":{"license_code":null,"medium_url":"https://a/1.jpg","attribution":"x"}},
            {"photo":{"license_code":"cc-by","medium_url":"https://a/2.jpg","attribution":"(c) A"}}]}]}""")
        assertEquals(listOf("https://a/2.jpg" to "(c) A"), got)
    }

    @Test fun aCrashIsKeptForTheNextStart() {
        val app = RuntimeEnvironment.getApplication()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }      // stands in for Android's own
        CrashLog.install(app)
        Thread { throw IllegalStateException("boom in details") }.apply { start(); join() }
        val report = CrashLog.take(app)!!
        assertTrue(report, "boom in details" in report && "PlantLens" in report)
        assertNull(CrashLog.take(app))
        Thread.setDefaultUncaughtExceptionHandler(before)
    }

    private fun shot(v: View, name: String, w: Int = 412, h: Int = 915) {
        val c = v.context
        v.measure(View.MeasureSpec.makeMeasureSpec(c.dp(w), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(c.dp(h), View.MeasureSpec.EXACTLY))
        v.layout(0, 0, c.dp(w), c.dp(h))
        val b = Bitmap.createBitmap(c.dp(w), c.dp(h), Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/shots").mkdirs()
        File("build/shots/$name").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun photo(sci: String): Bitmap? = readPhotos(photos, id.indexOf(label(sci))).firstOrNull()
        ?.let { BitmapFactory.decodeByteArray(it.jpeg, 0, it.jpeg.size) }

    private fun warned(sci: String) = lookAlikes(listOf(sci)).map { t ->
        val l = t.other.names.firstNotNullOfOrNull { if (' ' in it) id.find(it) else id.inGenus(it, 40).firstOrNull { g -> photos.has(id.indexOf(g)) } }
        Warned(t, l?.let { photo(it.sci) }, l)
    }

    @Test fun newScreens() {
        val app = RuntimeEnvironment.getApplication()
        val compare = CompareScreen(app)
        compare.show(CompareData("Likely, not certain. Compare before you rely on it.", Tone.FAIR, Flaw.BLURRY,
            listOf("Daucus carota" to 58, "Conium maculatum" to 24, "Achillea millefolium" to 7).map { (s, p) -> Candidate(label(s), p, photo(s)) },
            warned("Daucus carota")))
        shot(compare, "compare.png")
        for ((sci, name) in listOf("Daucus carota" to "plant_carrot", "Toxicodendron radicans" to "plant_ivy")) {
            val screen = PlantScreen(app)
            val i = id.indexOf(label(sci))
            screen.show(PlantData(label(sci), readPage(pages, i),
                readPhotos(photos, i).map { BitmapFactory.decodeByteArray(it.jpeg, 0, it.jpeg.size) to it.credit },
                Origin.INTRODUCED, warned(sci), 7))
            shot(screen, "$name.png")
            shot(screen, "${name}_long.png", h = 3600)
        }
        val near = ExploreScreen(app)
        val spots = listOf("Asclepias syriaca", "Daucus carota", "Toxicodendron radicans", "Acer rubrum").map { s ->
            val l = label(s)
            Spot(l.title, l.sci, "native  ·  in bloom", dangerNote(l), false, photo(s), true, l.genus in TREES, l)
        }
        near.show(ExploreData(spots, spots, "", 0, 0, emptyList()))
        shot(near, "near.png")
        val card = Screen(app, View(app))
        card.insets(app.dp(36), app.dp(24))
        card.card.show(card(Result(Level.SPECIES, 0.71f, "Wild carrot", listOf(Guess(label("Daucus carota"), 0.71f), Guess(label("Conium maculatum"), 0.2f)))))
        card.card.hold(ResultCard.Hold.OFFER)
        card.compare.visibility = View.VISIBLE
        card.tip.text = Flaw.SMALL.tip; card.tip.visibility = View.VISIBLE
        card.update.text = "Version 0.7 is ready  ·  tap to update"; card.update.visibility = View.VISIBLE
        shot(card, "live_twin.png", 360, 720)
        val review = Review(app)
        review.show(Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888), true)
        review.advise(Flaw.BLURRY)
        shot(review, "review_retake.png", 360, 720)
    }
}
