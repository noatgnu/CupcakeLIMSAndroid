package info.proteo.cupcakelims.bench.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

object BenchEntityResolver {
    fun bestReagentMatch(
        query: String,
        candidates: List<BenchReagentCandidate>,
        minimumScore: Double = 0.45
    ): BenchReagentCandidate? {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return null
        var best: BenchReagentCandidate? = null
        var bestScore = 0.0
        for (candidate in candidates) {
            val score = similarity(normalizedQuery, normalize(candidate.name))
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return if (bestScore >= minimumScore) best else null
    }

    fun bestColumnMatch(
        query: String,
        candidates: List<BenchMetadataColumnCandidate>,
        minimumScore: Double = 0.45
    ): BenchMetadataColumnCandidate? {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return null
        var best: BenchMetadataColumnCandidate? = null
        var bestScore = 0.0
        for (candidate in candidates) {
            val names = listOfNotNull(candidate.displayName, candidate.name, stripSdrfWrapper(candidate.name))
            val score = names.maxOfOrNull { similarity(normalizedQuery, normalize(it)) } ?: 0.0
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return if (bestScore >= minimumScore) best else null
    }

    fun resolveMetadataValue(
        query: String,
        columnName: String,
        favourites: List<BenchFavouriteCandidate>,
        ontologyCandidates: List<BenchOntologyCandidate>
    ): Pair<String, String> {
        val normalizedQuery = normalize(query)
        val columnFavourites = favourites.filter { it.columnName.equals(columnName, ignoreCase = true) }

        var bestFav: BenchFavouriteCandidate? = null
        var bestFavScore = 0.0
        for (fav in columnFavourites) {
            val labels = listOfNotNull(fav.displayValue, fav.value)
            val score = labels.maxOfOrNull { similarity(normalizedQuery, normalize(it)) } ?: 0.0
            if (score > bestFavScore) {
                bestFavScore = score
                bestFav = fav
            }
        }
        if (bestFav != null && bestFavScore >= 0.72) {
            return bestFav.value to "favourite"
        }

        var bestOntology: BenchOntologyCandidate? = null
        var bestOntologyScore = 0.0
        for (term in ontologyCandidates) {
            val score = similarity(normalizedQuery, normalize(term.displayName))
            if (score > bestOntologyScore) {
                bestOntologyScore = score
                bestOntology = term
            }
        }
        if (bestOntology != null && bestOntologyScore >= 0.65) {
            return bestOntology.formattedValue to "ontology"
        }

        return query.trim() to "literal"
    }

    fun calculateMolarityMass(
        concentration: Double,
        concentrationUnit: String,
        volume: Double,
        volumeUnit: String,
        molecularWeight: Double,
        reagentName: String? = null
    ): BenchMolarityCalculationResult? {
        if (concentration <= 0.0 || volume <= 0.0 || molecularWeight <= 0.0) return null
        val molarFactor = molarityFactorToMolar(concentrationUnit) ?: return null
        val volumeFactor = volumeFactorToLiters(volumeUnit) ?: return null
        val moles = (concentration * molarFactor) * (volume * volumeFactor)
        val grams = moles * molecularWeight
        val (displayValue, displayUnit) = when {
            grams >= 1.0 -> grams to "g"
            grams >= 1e-3 -> (grams * 1e3) to "mg"
            grams >= 1e-6 -> (grams * 1e6) to "µg"
            else -> (grams * 1e9) to "ng"
        }
        val formatted = formatNumber(displayValue)
        val spokenUnit = when (displayUnit) {
            "g" -> "grams"
            "mg" -> "milligrams"
            "µg" -> "micrograms"
            else -> "nanograms"
        }
        val reagentSuffix = reagentName?.takeIf { it.isNotBlank() }?.let { " of $it" }.orEmpty()
        return BenchMolarityCalculationResult(
            massGrams = grams,
            displayValue = displayValue,
            displayUnit = displayUnit,
            spokenSummary = "Weigh $formatted $spokenUnit$reagentSuffix."
        )
    }

    private fun molarityFactorToMolar(unit: String): Double? = when (unit) {
        "M" -> 1.0
        "mM" -> 1e-3
        "µM" -> 1e-6
        "nM" -> 1e-9
        else -> null
    }

    private fun volumeFactorToLiters(unit: String): Double? = when (unit) {
        "L" -> 1.0
        "mL" -> 1e-3
        "µL" -> 1e-6
        "nL" -> 1e-9
        else -> null
    }

    private fun formatNumber(value: Double): String = when {
        abs(round(value) - value) < 0.005 -> String.format(Locale.US, "%.0f", value)
        value >= 10.0 -> String.format(Locale.US, "%.1f", value)
        else -> String.format(Locale.US, "%.2f", value)
    }

    fun stripSdrfWrapper(columnName: String): String {
        val open = columnName.indexOf('[')
        val close = columnName.lastIndexOf(']')
        return if (open >= 0 && close > open) columnName.substring(open + 1, close) else columnName
    }

    fun normalize(text: String): String =
        text.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    fun similarity(query: String, target: String): Double {
        if (query.isEmpty() || target.isEmpty()) return 0.0
        if (query == target) return 1.0
        if (target.startsWith(query)) return 0.92
        if (target.contains(query)) return 0.85
        val queryTokens = query.split(' ').filter { it.isNotEmpty() }.toSet()
        val targetTokens = target.split(' ').filter { it.isNotEmpty() }.toSet()
        if (queryTokens.isNotEmpty() && targetTokens.containsAll(queryTokens)) {
            return 0.82
        }
        val overlap = queryTokens.intersect(targetTokens).size.toDouble()
        val union = queryTokens.union(targetTokens).size.toDouble()
        val jaccard = if (union > 0.0) overlap / union else 0.0
        val lev = normalizedLevenshtein(query, target)
        return max(jaccard * 0.9, lev)
    }

    private fun normalizedLevenshtein(lhs: String, rhs: String): Double {
        val maxLen = max(lhs.length, rhs.length)
        if (maxLen == 0) return 1.0
        var previous = IntArray(rhs.length + 1) { it }
        var current = IntArray(rhs.length + 1)
        for (i in 1..lhs.length) {
            current[0] = i
            for (j in 1..rhs.length) {
                val cost = if (lhs[i - 1] == rhs[j - 1]) 0 else 1
                current[j] = min(
                    min(previous[j] + 1, current[j - 1] + 1),
                    previous[j - 1] + cost
                )
            }
            val tmp = previous
            previous = current
            current = tmp
        }
        return max(0.0, 1.0 - previous[rhs.length].toDouble() / maxLen.toDouble())
    }
}
