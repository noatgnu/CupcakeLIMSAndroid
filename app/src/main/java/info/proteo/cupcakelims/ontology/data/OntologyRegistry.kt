package info.proteo.cupcakelims.ontology.data

enum class OntologyMatchType(val wireValue: String, val label: String) {
    CONTAINS("contains", "Contains"),
    STARTS_WITH("startswith", "Starts With")
}

object OntologyRegistry {
    const val MIN_QUERY_LENGTH = 2

    val termTypeKeys = listOf(
        "tissue",
        "species",
        "human_disease",
        "subcellular_location",
        "unimod",
        "ms_unique_vocabularies",
        "ncbi_taxonomy",
        "chebi",
        "mondo",
        "uberon",
        "cell_ontology",
        "psi_ms",
        "bto",
        "doid",
        "protocols_io_reagent",
        "protocols_io_unit"
    )

    val displayNames = mapOf(
        "tissue" to "Tissue",
        "species" to "Species",
        "human_disease" to "Human Disease",
        "subcellular_location" to "Subcellular Location",
        "unimod" to "Unimod (PTMs)",
        "ms_unique_vocabularies" to "MS Unique Vocabularies",
        "ncbi_taxonomy" to "NCBI Taxonomy",
        "chebi" to "ChEBI Compounds",
        "mondo" to "MONDO Disease",
        "uberon" to "Uberon Anatomy",
        "cell_ontology" to "Cell Ontology",
        "psi_ms" to "PSI-MS",
        "bto" to "BRENDA Tissue Ontology",
        "doid" to "Disease Ontology",
        "protocols_io_reagent" to "protocols.io Reagent",
        "protocols_io_unit" to "protocols.io Unit",
        "system" to "Column Templates",
        "sdrf" to "SDRF Schemas"
    )

    val onlineOnlySearchTypeKeys = setOf("protocols_io_reagent", "protocols_io_unit")

    val defaultDisabled = setOf("ncbi_taxonomy", "chebi")

    val defaultEnabled: Set<String> = termTypeKeys.filterNot { it in defaultDisabled }.toSet()

    fun displayName(typeKey: String): String = displayNames[typeKey] ?: typeKey
}
