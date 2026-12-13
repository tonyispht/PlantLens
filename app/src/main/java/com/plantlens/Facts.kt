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
        "Hippomane mancinella, Oenanthe crocata"
    ).forEach { put(it, Danger.DEADLY) }
    list(
        "Toxicodendron, Heracleum mantegazzianum, Heracleum maximum, Heracleum sphondylium, Pastinaca sativa, " +
        "Urtica, Laportea canadensis, Cnidoscolus, Euphorbia, Ruta graveolens, Metopium toxiferum"
    ).forEach { put(it, Danger.SKIN) }
    list(
        "Phytolacca americana, Actaea, Solanum dulcamara, Solanum nigrum, Solanum carolinense, Podophyllum peltatum, " +
        "Rhododendron, Kalmia, Aesculus, Lantana camara, Melia azedarach, Prunus serotina, Ageratina altissima, " +
        "Asclepias, Apocynum, Arisaema, Dieffenbachia, Narcissus, Delphinium, Helleborus, Wisteria, Ligustrum, " +
        "Ilex, Euonymus, Menispermum canadense, Cycas revoluta, Lilium, Hemerocallis, Monstera, Philodendron, Epipremnum aureum, Spathiphyllum"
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

/**
 * Plants that harm cats and dogs. Checked against the ASPCA's toxic plant lists for cats and dogs
 * (aspca.org/toxic) and, for grapes and jimson weed, Pet Poison Helpline. Some entries are widened
 * from the listed species to the whole genus, to err on the side of warning. A plant missing from
 * this list is NOT thereby safe, and the app never says one is.
 */
class PetFact(val cats: Boolean, val dogs: Boolean, val deadly: Boolean) {
    val threshold get() = if (deadly) 0.04f else 0.15f
    val banner: String get() {
        val who = if (cats && dogs) "CATS & DOGS" else if (cats) "CATS" else "DOGS"
        return if (deadly) "CAN KILL $who" else "TOXIC TO $who"
    }
}

val PET_HAZARDS: Map<String, PetFact> = buildMap {
    fun add(fact: PetFact, names: String) = list(names).forEach { put(it, fact) }
    add(PetFact(cats = true, dogs = false, deadly = true), "Lilium, Hemerocallis")
    add(PetFact(cats = true, dogs = true, deadly = true),
        "Cycas, Zamia, Nerium oleander, Taxus, Digitalis, Colchicum, Convallaria, Ricinus communis, Abrus precatorius")
    add(PetFact(cats = true, dogs = true, deadly = false),
        "Rhododendron, Kalmia, Dieffenbachia, Philodendron, Epipremnum aureum, Spathiphyllum, Zantedeschia, Monstera, " +
        "Tulipa, Narcissus, Hyacinthus, Allium, Aloe vera, Crassula ovata, Dracaena, Ficus benjamina, Hedera, " +
        "Euphorbia pulcherrima, Euphorbia tirucalli, Kalanchoe, Cyclamen, Hydrangea, Iris, Wisteria, Melia azedarach, " +
        "Aesculus, Asclepias, Lantana camara, Brunfelsia, Schefflera, Datura")
    add(PetFact(cats = false, dogs = true, deadly = false), "Vitis, Macadamia")
}

/** Genera that are mostly trees, for the tree badge. */
val TREES: Set<String> = list(
    "Abies, Acer, Aesculus, Ailanthus, Albizia, Alnus, Amelanchier, Arbutus, Asimina, Betula, Carpinus, Carya, " +
    "Castanea, Catalpa, Cedrus, Celtis, Cercis, Chamaecyparis, Cladrastis, Cornus, Crataegus, Cupressus, Diospyros, " +
    "Eucalyptus, Fagus, Fraxinus, Ginkgo, Gleditsia, Gymnocladus, Halesia, Juglans, Juniperus, Larix, Liquidambar, " +
    "Liriodendron, Maclura, Magnolia, Malus, Metasequoia, Morus, Nyssa, Ostrya, Oxydendrum, Paulownia, Picea, Pinus, " +
    "Platanus, Populus, Prunus, Pseudotsuga, Pyrus, Quercus, Robinia, Salix, Sassafras, Sequoia, Sequoiadendron, " +
    "Taxodium, Thuja, Tilia, Tsuga, Ulmus, Zelkova"
).toSet()
