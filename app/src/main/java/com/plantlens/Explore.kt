package com.plantlens

import java.time.Instant
import java.time.ZoneId

/* Daily missions, streaks and badges, all worked out from the journal. Pure Kotlin. */

private const val MISSIONS = 3
private const val POOL = 40     // missions come from the commonest plants around, so they can be found

/**
 * Three plants to look for on [day], the same all day. [nearby] is commonest first. Plants that are
 * deadly or harm the skin are never asked for, and species not yet collected come first.
 */
fun pickMissions(nearby: List<Label>, collected: Set<String>, day: Long): List<Label> {
    val safe = nearby.filter {
        val danger = HAZARDS[it.sci] ?: HAZARDS[it.genus]
        danger != Danger.DEADLY && danger != Danger.SKIN
    }.take(POOL)
    val random = java.util.Random(day * -7046029254386353131L)
    val (old, new) = safe.partition { it.sci in collected }
    return (new.shuffled(random) + old.shuffled(random)).distinctBy { it.genus }.take(MISSIONS)
}

fun dayOf(time: Long, zone: ZoneId): Long = Instant.ofEpochMilli(time).atZone(zone).toLocalDate().toEpochDay()

/** Done by photographing the species with the camera on the day; old pictures from the gallery do not count. */
fun missionDone(sci: String, entries: List<Entry>, day: Long, zone: ZoneId): Boolean =
    entries.any { it.live && it.sci == sci && dayOf(it.time, zone) == day }

/** Days in a row with a mission done, up to today, or up to yesterday while today is still open. */
fun streak(done: Set<Long>, today: Long): Int {
    var day = if (today in done) today else today - 1
    var n = 0
    while (day in done) { n++; day-- }
    return n
}

class Badge(val title: String, val detail: String, val have: Int, val need: Int) {
    val earned get() = have >= need
}

fun badges(entries: List<Entry>, lookup: (String) -> Label?, bestStreak: Int): List<Badge> {
    val named = entries.filter { it.sci.isNotEmpty() }
    val species = named.map { it.sci }.toSet()
    val labels = species.mapNotNull(lookup)
    fun distinct(test: (Entry) -> Boolean) = named.filter(test).map { it.sci }.toSet().size
    val goal = listOf(10, 25, 50, 100, 250).firstOrNull { it > species.size } ?: 500
    return listOf(
        Badge("First find", "Name your first species", species.size, 1),
        Badge("Collector", "Collect $goal species", species.size, goal),
        Badge("Tree spotter", "Collect 10 kinds of tree", labels.count { it.genus in TREES }, 10),
        Badge("Family album", "Find plants from 10 families", labels.map { it.family }.filter { it.isNotEmpty() }.toSet().size, 10),
        Badge("Native friend", "Collect 5 native species", distinct { it.origin == Origin.NATIVE }, 5),
        Badge("Invader alert", "Spot an invasive plant", distinct { it.origin == Origin.INVASIVE }, 1),
        Badge("On a roll", "Do a mission 3 days running", bestStreak, 3),
    )
}
