package info.proteo.cupcakelims.metadata.data

import info.proteo.cupcakelims.BuildConfig

object SdrfAnnotationTool {
    const val HEADER = "comment[sdrf annotation tool]"
    private val HEADERS = setOf(HEADER, "comment[tool metadata]")
    private const val APP_NAME = "cupcake-android"
    private val VERSION = Regex("""^\d[\d.]*[\w.-]*$""")

    fun value(version: String?): String {
        val cleaned = version.orEmpty().trim()
        return "$APP_NAME v${if (VERSION.matches(cleaned)) cleaned else "0"}"
    }

    val current: String
        get() = value(BuildConfig.VERSION_NAME)

    fun applied(tool: String, rows: List<List<String>>): List<List<String>> {
        val headerRow = rows.firstOrNull() ?: return rows
        val names = headerRow.map { it.trim().lowercase() }
        val matches = names.indices.filter { names[it] in HEADERS }
        if (matches.isNotEmpty()) {
            val first = matches.first()
            val dropped = matches.drop(1).toSet()
            val kept = names.indices.filterNot { it in dropped }
            return rows.mapIndexed { offset, row ->
                kept.map { column ->
                    when {
                        column == first -> if (offset == 0) HEADER else tool
                        else -> row.getOrElse(column) { "" }
                    }
                }
            }
        }
        val index = names.indexOfFirst { it.startsWith("factor value[") }.takeIf { it >= 0 } ?: names.size
        return rows.mapIndexed { offset, row ->
            row.toMutableList().apply { add(minOf(index, size), if (offset == 0) HEADER else tool) }
        }
    }
}
