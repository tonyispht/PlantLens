package com.plantlens

/* Hazard and invasive lists. Names are either a genus ("Cicuta") or a species ("Conium maculatum"). */

enum class Danger(val banner: String, val threshold: Float) {
    // The worse the outcome, the less suspicion it takes to warn.
    DEADLY("DEADLY IF EATEN", 0.04f),
    SKIN("DO NOT TOUCH", 0.08f),
    TOXIC("POISONOUS IF EATEN", 0.15f),
}

private fun list(s: String) = s.split(",").map { it.trim() }.filter { it.isNotEmpty() }

val HAZARDS: Map<String, Danger> = buildMap {
    list(
        "Cicuta, Conium maculatum, Atropa bella-donna, Taxus, Nerium oleander, Aconitum, Digitalis, Datura, " +
        "Brugmansia, Ricinus communis, Abrus precatorius, Veratrum, Colchicum, Toxicoscordion, Convallaria, " +
        "Hippomane mancinella"
    ).forEach { put(it, Danger.DEADLY) }
    list(
        "Toxicodendron, Heracleum mantegazzianum, Heracleum maximum, Heracleum sphondylium, Pastinaca sativa, " +
        "Urtica, Laportea canadensis, Cnidoscolus, Euphorbia, Ruta graveolens, Metopium toxiferum"
    ).forEach { put(it, Danger.SKIN) }
    list(
        "Phytolacca americana, Actaea, Solanum dulcamara, Solanum nigrum, Solanum carolinense, Podophyllum peltatum, " +
        "Rhododendron, Kalmia, Aesculus, Lantana camara, Melia azedarach, Prunus serotina, Ageratina altissima, " +
        "Asclepias, Apocynum, Arisaema, Dieffenbachia, Narcissus, Delphinium, Helleborus, Wisteria, Ligustrum, " +
        "Ilex, Euonymus, Cycas revoluta, Lilium, Hemerocallis, Monstera, Philodendron, Epipremnum aureum, Spathiphyllum"
    ).forEach { put(it, Danger.TOXIC) }
}

/** Well-known invaders in North America. Only flagged where the plant is also recorded as introduced. */
val INVASIVE: Set<String> = list(
    "Reynoutria japonica, Ailanthus altissima, Pueraria montana, Alliaria petiolata, Lythrum salicaria, " +
    "Berberis thunbergii, Rosa multiflora, Elaeagnus umbellata, Lonicera maackii, Lonicera japonica, " +
    "Celastrus orbiculatus, Pyrus calleryana, Microstegium vimineum, Persicaria perfoliata, Ligustrum sinense, " +
    "Euonymus alatus, Hedera helix, Acer platanoides, Paulownia tomentosa, Rhamnus cathartica, Frangula alnus, " +
    "Heracleum mantegazzianum, Centaurea stoebe, Bromus tectorum, Tamarix ramosissima, Pontederia crassipes, " +
    "Hydrilla verticillata, Myriophyllum spicatum, Imperata cylindrica, Melaleuca quinquenervia, " +
    "Schinus terebinthifolia, Triadica sebifera, Wisteria sinensis, Vinca minor, Ficaria verna, Cirsium arvense, " +
    "Euphorbia virgata, Albizia julibrissin, Nandina domestica, Dioscorea polystachya, Lespedeza cuneata, " +
    "Sorghum halepense, Arundo donax, Cytisus scoparius, Rubus armeniacus, Rubus phoenicolasius, " +
    "Ampelopsis glandulosa, Vincetoxicum nigrum, Phragmites australis, Conium maculatum, Pastinaca sativa"
).toSet()
