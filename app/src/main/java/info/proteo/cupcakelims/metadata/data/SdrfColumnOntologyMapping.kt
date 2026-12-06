package info.proteo.cupcakelims.metadata.data

data class SdrfColumnOntologyConfig(
    val ontologyType: String,
    val customFiltersJson: String? = null
)

data class MetadataValueSuggestion(
    val id: String,
    val displayName: String,
    val accession: String?,
    val description: String?,
    val formattedValue: String
)

object SdrfColumnOntologyMapping {
    fun defaultConfig(columnName: String): SdrfColumnOntologyConfig? =
        when (columnName.trim().lowercase()) {
            "characteristics[organism]" -> SdrfColumnOntologyConfig("species")
            "characteristics[disease]" -> SdrfColumnOntologyConfig("human_disease")
            "characteristics[organism part]" -> SdrfColumnOntologyConfig("tissue")
            "characteristics[cell type]" -> SdrfColumnOntologyConfig("cell_ontology")
            "comment[instrument]" -> SdrfColumnOntologyConfig(
                "ms_unique_vocabularies",
                """{"ms_unique_vocabularies":{"term_type":"instrument"}}"""
            )
            "comment[modification parameters]" -> SdrfColumnOntologyConfig("unimod")
            "comment[ms2 analyzer type]" -> SdrfColumnOntologyConfig(
                "ms_unique_vocabularies",
                """{"ms_unique_vocabularies":{"term_type":"mass analyzer type"}}"""
            )
            "comment[cleavage agent details]" -> SdrfColumnOntologyConfig(
                "ms_unique_vocabularies",
                """{"ms_unique_vocabularies":{"term_type":"cleavage agent"}}"""
            )
            "characteristics[ancestry category]" -> SdrfColumnOntologyConfig(
                "ms_unique_vocabularies",
                """{"ms_unique_vocabularies":{"term_type":"ancestral category"}}"""
            )
            "characteristics[sex]" -> SdrfColumnOntologyConfig(
                "ms_unique_vocabularies",
                """{"ms_unique_vocabularies":{"term_type":"sex"}}"""
            )
            "characteristics[developmental stage]" -> SdrfColumnOntologyConfig(
                "ms_unique_vocabularies",
                """{"ms_unique_vocabularies":{"term_type":"developmental stage"}}"""
            )
            "comment[label]" -> SdrfColumnOntologyConfig(
                "ms_unique_vocabularies",
                """{"ms_unique_vocabularies":{"term_type":"sample attribute"}}"""
            )
            else -> null
        }

    fun formatSuggestionValue(displayName: String, name: String?, accession: String?): String {
        val resolvedName = name?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedAccession = accession?.trim()?.takeIf { it.isNotEmpty() }
        return if (resolvedName != null) {
            if (resolvedAccession != null) {
                "NT=$resolvedName;AC=$resolvedAccession"
            } else {
                resolvedName
            }
        } else {
            displayName
        }
    }
}
