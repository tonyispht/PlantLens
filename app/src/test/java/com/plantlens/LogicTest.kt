package com.plantlens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LogicTest {
    private val assets = File("src/main/assets")
    private val lines by lazy { File(assets, "labels.tsv").readLines() }
    private val index by lazy { File(assets, "index.bin").readBytes() }
    private val id by lazy { Identifier(lines, index) }

    private fun vectorFor(sci: String): FloatArray {
        val row = lines.indexOfFirst { it.startsWith("1\t$sci\t") }
        check(row >= 0) { sci }
        return FloatArray(768) { index[row * 768 + it] / 400.3408f }
    }

    private fun label(sci: String, family: String = "F") = Label(1, sci, "", sci.split(" ")[0], family, "O")

    private val day = LocalDate.of(2026, 12, 8).toEpochDay()
    private fun noon(d: Long) = d * 86_400_000L + 43_200_000L
    private fun entry(sci: String, d: Long = day, live: Boolean = true, origin: Origin = Origin.UNKNOWN) =
        Entry("content://x/$sci$d$live", sci, sci, "LIKELY", null, noon(d), null, null, origin = origin, live = live)

    @Test fun petWarnings() {
        fun pet(sci: String) = id.identifyOnce(vectorFor(sci)).pet?.fact
        val lily = pet("Lilium lancifolium")!!
        assertTrue(lily.deadly && lily.cats && !lily.dogs)
        val sago = pet("Cycas revoluta")!!
        assertTrue(sago.deadly && sago.cats && sago.dogs)
        val pothos = pet("Epipremnum aureum")!!
        assertTrue(!pothos.deadly && pothos.cats && pothos.dogs)
        val grape = pet("Vitis labrusca")!!
        assertTrue(grape.dogs && !grape.cats)
        assertNull(pet("Quercus alba"))
        assertTrue(card(id.identifyOnce(vectorFor("Lilium lancifolium"))).pet!!.startsWith("CAN KILL CATS · "))
    }

    @Test fun petNamesExist() {
        val species = HashSet<String>(); val genera = HashSet<String>()
        for (l in lines) l.split('\t').let { if (it[0] == "1") { species.add(it[1]); genera.add(it[3]) } }
        assertEquals(emptyList<String>(), PET_HAZARDS.keys.filter { if (' ' in it) it !in species else it !in genera })
        assertEquals(emptyList<String>(), TREES.filter { it !in genera })
    }

    @Test fun whatIsAroundNow() {
        val regions = Regions(File(assets, "geo.bin").readBytes())
        val here = regions.nearby(40.27, -76.88, 12)!!
        assertTrue(here.size >= 40)
        assertTrue(here.all { id.plants[it] })
        assertEquals(here.size, here.toSet().size)
        assertNotEquals(here.take(20).toList(), regions.nearby(40.27, -76.88, 6)!!.take(20).toList())
        assertNull(regions.nearby(-50.0, -130.0, 6))
    }

    private val around = listOf(
        "Cicuta maculata", "Toxicodendron radicans", "Acer rubrum", "Acer saccharum", "Quercus alba",
        "Pinus strobus", "Fagus grandifolia", "Ilex opaca", "Hamamelis virginiana", "Betula lenta",
    ).map { label(it) }

    @Test fun missionsAreSafeVariedAndSteady() {
        val seen = HashSet<List<String>>()
        for (d in day until day + 30) {
            val m = pickMissions(around, emptySet(), d)
            assertEquals(3, m.size)
            assertEquals(3, m.map { it.genus }.toSet().size)
            assertFalse(m.any { it.genus == "Cicuta" || it.genus == "Toxicodendron" })
            assertEquals(m.map { it.sci }, pickMissions(around, emptySet(), d).map { it.sci })
            seen.add(m.map { it.sci })
        }
        assertTrue(seen.size > 5)
        // species already collected are only used when there is nothing new left
        val have = setOf("Acer rubrum", "Acer saccharum", "Quercus alba", "Pinus strobus", "Fagus grandifolia")
        assertTrue(pickMissions(around, have, day).none { it.sci in have })
        assertEquals(3, pickMissions(around, around.map { it.sci }.toSet(), day).size)
    }

    @Test fun missionNeedsTodaysCamera() {
        val utc = ZoneOffset.UTC
        assertTrue(missionDone("Acer rubrum", listOf(entry("Acer rubrum")), day, utc))
        assertFalse(missionDone("Acer rubrum", listOf(entry("Acer rubrum", live = false)), day, utc))
        assertFalse(missionDone("Acer rubrum", listOf(entry("Acer rubrum", day - 1)), day, utc))
        assertFalse(missionDone("Acer rubrum", listOf(entry("Quercus alba")), day, utc))
    }

    @Test fun streaks() {
        assertEquals(3, streak(setOf(day, day - 1, day - 2, day - 5), day))
        assertEquals(3, streak(setOf(day - 1, day - 2, day - 3), day))   // today not done yet
        assertEquals(0, streak(setOf(day - 2, day - 3), day))
        assertEquals(0, streak(emptySet(), day))
    }

    @Test fun badgesCountDistinctSpecies() {
        val known = listOf(label("Acer rubrum", "Sapindaceae"), label("Quercus alba", "Fagaceae"),
            label("Ailanthus altissima", "Simaroubaceae"), label("Trillium erectum", "Melanthiaceae")).associateBy { it.sci }
        val entries = listOf(
            entry("Acer rubrum", origin = Origin.NATIVE), entry("Acer rubrum", day - 1, origin = Origin.NATIVE),
            entry("Quercus alba", origin = Origin.NATIVE), entry("Ailanthus altissima", origin = Origin.INVASIVE),
            entry("Trillium erectum"), entry(""),
        )
        val b = badges(entries, known::get, 4).associateBy { it.title }
        assertEquals(4, b.getValue("Collector").have)
        assertEquals(10, b.getValue("Collector").need)
        assertTrue(b.getValue("First find").earned)
        assertEquals(3, b.getValue("Tree spotter").have)
        assertEquals(2, b.getValue("Native friend").have)
        assertTrue(b.getValue("Invader alert").earned)
        assertEquals(4, b.getValue("Family album").have)
        assertTrue(b.getValue("On a roll").earned)
    }

    @Test fun journalReadsOldAndNewEntries() {
        val c = RuntimeEnvironment.getApplication()
        File(c.filesDir, "journal.json").writeText("""[{"uri":"content://x/old","title":"Old","sci":"Acer rubrum","chip":"LIKELY","time":5}]""")
        val j = Journal(c)
        assertFalse(j.entries[0].live)
        assertEquals(Origin.UNKNOWN, j.entries[0].origin)
        assertNull(j.entries[0].raw)
        j.add(Entry("content://x/new", "New", "", "LIKELY", null, 6, null, null,
            pet = "CAN KILL CATS · New", origin = Origin.NATIVE, live = true, raw = "1.jpg"))
        val again = Journal(c).entries[0]
        assertEquals("CAN KILL CATS · New", again.pet)
        assertEquals(Origin.NATIVE, again.origin)
        assertTrue(again.live)
        assertEquals("1.jpg", again.raw)
    }
}
