package com.plantlens

/*
 * Plants that get mistaken for a dangerous one. Pure Kotlin.
 *
 * A warning is raised from the SAFER side too: if the picture reads as wild carrot, water hemlock is
 * named even when the model gave it no weight at all. The features listed are the usual field marks
 * from university extension and state agency guides. They help rule a plant out; they never prove a
 * plant is safe, and the screens say so.
 */

/** [names] are genera ("Daucus") or species ("Pastinaca sativa"). [tell] is how to know this one. */
class Kin(val common: String, val names: List<String>, val tell: String)

class LookAlike(val plant: Kin, val twin: Kin, val danger: Danger)

private fun kin(common: String, names: String, tell: String) = Kin(common, names.split(",").map { it.trim() }, tell)

private val WATER_HEMLOCK = kin("Water hemlock", "Cicuta",
    "Smooth, hairless stem, often streaked purple. Side veins of the leaflets mostly end in the notches between teeth. Wet ground.")
private val POISON_HEMLOCK = kin("Poison hemlock", "Conium maculatum",
    "Smooth, hairless stem with purple blotches. No dark flower in the middle of the head. Musty smell.")
private val WILD_CARROT = kin("Wild carrot (Queen Anne's lace)", "Daucus carota",
    "Hairy stem without purple blotches, often one dark floret in the centre, forked bracts under the flower head.")
private val POISON_IVY = kin("Poison ivy or oak", "Toxicodendron radicans, Toxicodendron rydbergii, Toxicodendron diversilobum, Toxicodendron pubescens",
    "Three leaflets, the middle one on a longer stalk. Leaves alternate on the stem. Whitish berries.")
private val DEATH_CAMAS = kin("Death camas", "Toxicoscordion",
    "Grass-like leaves and a bulb with NO onion smell. Cream flowers.")
private val FALSE_HELLEBORE = kin("False hellebore", "Veratrum",
    "Broad, strongly pleated leaves climbing a single stalk. No onion smell.")
private val LILY_OF_VALLEY = kin("Lily of the valley", "Convallaria",
    "Two or three smooth upright leaves, small white bells, red berries. No onion smell.")
private val RAMPS = kin("Ramps (wild leek)", "Allium tricoccum, Allium ursinum",
    "Smells clearly of onion or garlic when a leaf is crushed. Flat smooth leaves rise straight from the ground.")

val LOOK_ALIKES: List<LookAlike> = listOf(
    LookAlike(WILD_CARROT, WATER_HEMLOCK, Danger.DEADLY),
    LookAlike(WILD_CARROT, POISON_HEMLOCK, Danger.DEADLY),
    LookAlike(kin("Wild chervil or sweet cicely", "Anthriscus, Osmorhiza",
        "Usually finely hairy stems without purple blotches."), POISON_HEMLOCK, Danger.DEADLY),
    LookAlike(kin("Angelica or water parsnip", "Angelica, Sium",
        "Angelica has rounded, ball-like flower heads; water parsnip leaves are divided only once."), WATER_HEMLOCK, Danger.DEADLY),
    LookAlike(kin("Elderberry", "Sambucus",
        "A woody shrub with bark. Water hemlock is a soft, hollow-stemmed herb that dies back each year."), WATER_HEMLOCK, Danger.DEADLY),
    LookAlike(kin("Elderberry", "Sambucus",
        "Woody stem, leaves made of several leaflets, flat-topped clusters."), kin("Pokeweed", "Phytolacca americana",
        "Soft magenta stem, single undivided leaves, long drooping clusters of berries."), Danger.TOXIC),
    LookAlike(kin("Cow parsnip or wild parsnip", "Heracleum maximum, Pastinaca sativa",
        "Shorter, without purple blotches and stiff white bristles together. Their sap burns skin too."),
        kin("Giant hogweed", "Heracleum mantegazzianum",
        "Very tall (often 3 m or more), huge deeply cut leaves, purple-blotched stem with stiff white hairs."), Danger.SKIN),
    LookAlike(kin("Virginia creeper", "Parthenocissus",
        "Usually five leaflets from one point. Young shoots can show only three. Blue-black berries."), POISON_IVY, Danger.SKIN),
    LookAlike(kin("Box elder seedling", "Acer negundo",
        "Leaves sit opposite each other in pairs; poison ivy leaves alternate."), POISON_IVY, Danger.SKIN),
    LookAlike(kin("Fragrant or skunkbush sumac", "Rhus aromatica, Rhus trilobata",
        "Middle leaflet has no real stalk; fuzzy red fruit."), POISON_IVY, Danger.SKIN),
    LookAlike(kin("Staghorn or smooth sumac", "Rhus typhina, Rhus glabra",
        "Upright cones of red fruit; leaflets usually toothed."), kin("Poison sumac", "Toxicodendron vernix",
        "Smooth-edged leaflets, drooping whitish berries, swamps and bogs."), Danger.SKIN),
    LookAlike(kin("Hog peanut or bramble", "Amphicarpaea bracteata, Rubus",
        "Brambles usually have prickles; hog peanut is a thin, delicate twining vine."), POISON_IVY, Danger.SKIN),
    LookAlike(RAMPS, LILY_OF_VALLEY, Danger.DEADLY),
    LookAlike(RAMPS, FALSE_HELLEBORE, Danger.DEADLY),
    LookAlike(kin("Wild onion or garlic", "Allium canadense, Allium vineale, Allium cernuum, Allium stellatum, Allium textile",
        "Smells clearly of onion or garlic."), DEATH_CAMAS, Danger.DEADLY),
    LookAlike(kin("Camas", "Camassia",
        "Blue to violet flowers. Out of flower the bulbs cannot safely be told apart."), DEATH_CAMAS, Danger.DEADLY),
    LookAlike(kin("Wild grape", "Vitis",
        "Forked tendrils, toothed leaves, several small seeds in each grape."),
        kin("Canada moonseed", "Menispermum canadense",
        "No tendrils, smooth-edged leaves, one flat crescent-shaped seed."), Danger.TOXIC),
    LookAlike(kin("Comfrey or mullein", "Symphytum, Verbascum",
        "Comfrey leaves are rough and smooth-edged; mullein is thickly woolly."), kin("Foxglove", "Digitalis",
        "Soft downy leaves with fine rounded teeth; tall spike of bell flowers."), Danger.DEADLY),
    LookAlike(kin("Blueberry or huckleberry", "Vaccinium, Gaylussacia",
        "Woody shrub; each berry has a small crown at the tip."), kin("Nightshades", "Atropa bella-donna, Solanum nigrum, Solanum dulcamara",
        "Soft stems; each berry sits on a star-shaped green cup, with no crown at the tip."), Danger.TOXIC),
    LookAlike(kin("Crocus", "Crocus", "Three stamens."),
        kin("Autumn crocus (meadow saffron)", "Colchicum", "Six stamens."), Danger.DEADLY),
)

/** One warning to show: the plant in the picture, and what it must not be confused with. */
class Twin(val seen: Kin, val other: Kin, val danger: Danger, val seenIsDangerous: Boolean) {
    val banner: String get() {
        val risk = when (danger) { Danger.DEADLY -> "deadly"; Danger.SKIN -> "burns or blisters skin"; Danger.TOXIC -> "poisonous" }
        return if (seenIsDangerous) "LOOK-ALIKE · also resembles ${other.common}" else "LOOK-ALIKE · ${other.common} ($risk)"
    }
}

private fun Kin.covers(sci: String) = names.any { it == sci || it == sci.substringBefore(' ') }

/**
 * Warnings for a set of candidate species, most likely first. Twins of a safer plant come first,
 * deadliest first; a dangerous plant that resembles a harmless one is noted after.
 */
fun lookAlikes(candidates: List<String>): List<Twin> {
    val found = ArrayList<Twin>()
    for (sci in candidates) for (pair in LOOK_ALIKES) {
        // A species listed on the dangerous side must not also match through a genus on the safe side.
        if (pair.twin.covers(sci)) found.add(Twin(pair.twin, pair.plant, pair.danger, seenIsDangerous = true))
        else if (pair.plant.covers(sci)) found.add(Twin(pair.plant, pair.twin, pair.danger, seenIsDangerous = false))
    }
    return found.distinctBy { it.seen.common + "|" + it.other.common }
        .sortedWith(compareBy<Twin> { it.seenIsDangerous }.thenBy { it.danger.ordinal })
}

/** Which of the model's guesses are worth checking for twins: the best one, and any real contender. */
fun contenders(r: Result): List<String> =
    r.top.filterIndexed { i, g -> i == 0 || g.prob >= 0.08f }.map { it.label.sci }
