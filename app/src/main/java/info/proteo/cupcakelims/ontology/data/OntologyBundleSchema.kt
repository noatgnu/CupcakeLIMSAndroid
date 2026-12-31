package info.proteo.cupcakelims.ontology.data

data class BundleColumns(
    val searchColumns: List<String>,
    val titleColumn: String,
    val accessionColumn: String? = null,
    val definitionColumn: String? = null,
    val synonymsColumn: String? = "synonyms"
)

object OntologyBundleSchema {

    private val columns = mapOf(
        "tissue" to BundleColumns(
            searchColumns = listOf("identifier", "accession", "synonyms"),
            titleColumn = "identifier",
            accessionColumn = "accession"
        ),
        "species" to BundleColumns(
            searchColumns = listOf("code", "official_name", "common_name", "synonym"),
            titleColumn = "official_name",
            accessionColumn = "code",
            synonymsColumn = "synonym"
        ),
        "human_disease" to BundleColumns(
            searchColumns = listOf("identifier", "acronym", "accession", "synonyms", "keywords"),
            titleColumn = "identifier",
            accessionColumn = "accession",
            definitionColumn = "definition"
        ),
        "subcellular_location" to BundleColumns(
            searchColumns = listOf("accession", "location_identifier", "synonyms", "keyword"),
            titleColumn = "location_identifier",
            accessionColumn = "accession",
            definitionColumn = "definition"
        ),
        "unimod" to BundleColumns(
            searchColumns = listOf("accession", "name"),
            titleColumn = "name",
            accessionColumn = "accession",
            definitionColumn = "definition",
            synonymsColumn = null
        ),
        "ms_unique_vocabularies" to BundleColumns(
            searchColumns = listOf("accession", "name"),
            titleColumn = "name",
            accessionColumn = "accession",
            definitionColumn = "definition",
            synonymsColumn = null
        ),
        "ncbi_taxonomy" to BundleColumns(
            searchColumns = listOf("scientific_name", "common_name", "synonyms", "tax_id"),
            titleColumn = "scientific_name",
            accessionColumn = "tax_id"
        ),
        "chebi" to BundleColumns(
            searchColumns = listOf("identifier", "name", "synonyms", "formula"),
            titleColumn = "name",
            accessionColumn = "identifier",
            definitionColumn = "definition"
        ),
        "mondo" to BundleColumns(
            searchColumns = listOf("identifier", "name", "synonyms"),
            titleColumn = "name",
            accessionColumn = "identifier",
            definitionColumn = "definition"
        ),
        "uberon" to BundleColumns(
            searchColumns = listOf("identifier", "name", "synonyms"),
            titleColumn = "name",
            accessionColumn = "identifier",
            definitionColumn = "definition"
        ),
        "cell_ontology" to BundleColumns(
            searchColumns = listOf("identifier", "name", "synonyms", "accession"),
            titleColumn = "name",
            accessionColumn = "identifier",
            definitionColumn = "definition"
        ),
        "psi_ms" to BundleColumns(
            searchColumns = listOf("identifier", "name", "synonyms"),
            titleColumn = "name",
            accessionColumn = "identifier",
            definitionColumn = "definition"
        ),
        "bto" to BundleColumns(
            searchColumns = listOf("identifier", "name", "synonyms"),
            titleColumn = "name",
            accessionColumn = "identifier",
            definitionColumn = "definition"
        ),
        "doid" to BundleColumns(
            searchColumns = listOf("identifier", "name", "synonyms"),
            titleColumn = "name",
            accessionColumn = "identifier",
            definitionColumn = "definition"
        )
    )

    fun columnsFor(typeKey: String): BundleColumns? = columns[typeKey]

    fun searchableTypeKeys(): Set<String> = columns.keys

    fun escapeLike(raw: String): String =
        raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    fun likePattern(raw: String, matchType: OntologyMatchType): String {
        val escaped = escapeLike(raw)
        return when (matchType) {
            OntologyMatchType.CONTAINS -> "%$escaped%"
            OntologyMatchType.STARTS_WITH -> "$escaped%"
        }
    }

    fun buildQuery(tableName: String, typeKey: String, limit: Int, filterTermType: Boolean = false): String? {
        val spec = columnsFor(typeKey) ?: return null
        val textMatch = spec.searchColumns.joinToString(" OR ") { "\"$it\" LIKE ? ESCAPE '\\'" }
        val where = if (filterTermType) "($textMatch) AND \"term_type\" = ? COLLATE NOCASE" else textMatch
        val selected = linkedSetOf<String>().apply {
            add(spec.titleColumn)
            spec.accessionColumn?.let { add(it) }
            spec.definitionColumn?.let { add(it) }
            spec.synonymsColumn?.let { add(it) }
            addAll(spec.searchColumns)
        }
        val projection = selected.joinToString(", ") { "\"$it\"" }
        return "SELECT $projection FROM \"$tableName\" WHERE $where LIMIT $limit"
    }
}
