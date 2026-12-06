package info.proteo.cupcakelims.ontology.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

sealed class OntologyTerm {
    abstract val id: String
    abstract val typeKey: String
    abstract val title: String
    abstract val accession: String?
    abstract val definition: String?

    data class Simple(
        override val id: String,
        override val typeKey: String,
        override val title: String,
        override val accession: String?,
        override val definition: String?,
        val synonyms: String? = null,
        val badge: String? = null
    ) : OntologyTerm()

    data class Taxonomy(
        override val id: String,
        override val typeKey: String,
        val scientificName: String,
        val commonName: String?,
        val synonyms: String?,
        val rank: String?,
        override val accession: String? = null,
        override val definition: String? = null
    ) : OntologyTerm() {
        override val title: String get() = scientificName
    }

    data class Unimod(
        override val id: String,
        override val title: String,
        override val accession: String?,
        override val definition: String?,
        val deltaMonoMass: Double?,
        val deltaComposition: String?
    ) : OntologyTerm() {
        override val typeKey: String get() = "unimod"
    }

    data class ChemicalCompound(
        override val id: String,
        override val title: String,
        override val accession: String?,
        override val definition: String?,
        val synonyms: String?,
        val formula: String?,
        val mass: String?,
        val charge: Int?,
        val inchi: String?,
        val smiles: String?
    ) : OntologyTerm() {
        override val typeKey: String get() = "chebi"
    }

    data class SubcellularLocation(
        override val id: String,
        override val title: String,
        override val accession: String?,
        override val definition: String?,
        val synonyms: String?,
        val topology: String?,
        val orientation: String?
    ) : OntologyTerm() {
        override val typeKey: String get() = "subcellular_location"
    }
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.dbl(key: String): Double? = str(key)?.toDoubleOrNull()

private fun JsonObject.int(key: String): Int? = str(key)?.toIntOrNull()

fun OntologySuggestionDto.toTerm(typeKey: String): OntologyTerm {
    val termId = "$typeKey:$id"
    val display = displayName ?: value ?: id
    val data = fullData

    return when (typeKey) {
        "unimod" -> OntologyTerm.Unimod(
            id = termId,
            title = data?.str("name") ?: display,
            accession = data?.str("accession") ?: value,
            definition = data?.str("definition") ?: description,
            deltaMonoMass = data?.dbl("delta_mono_mass"),
            deltaComposition = data?.str("delta_composition")
        )

        "ncbi_taxonomy" -> OntologyTerm.Taxonomy(
            id = termId,
            typeKey = typeKey,
            scientificName = data?.str("scientific_name") ?: display,
            commonName = data?.str("common_name") ?: description,
            synonyms = data?.str("synonyms"),
            rank = data?.str("rank")
        )

        "species" -> OntologyTerm.Taxonomy(
            id = termId,
            typeKey = typeKey,
            scientificName = data?.str("official_name") ?: display,
            commonName = data?.str("common_name") ?: description,
            synonyms = data?.str("synonym"),
            rank = null
        )

        "chebi" -> OntologyTerm.ChemicalCompound(
            id = termId,
            title = data?.str("name") ?: display,
            accession = data?.str("identifier") ?: value,
            definition = data?.str("definition") ?: description,
            synonyms = data?.str("synonyms"),
            formula = data?.str("formula"),
            mass = data?.str("mass"),
            charge = data?.int("charge"),
            inchi = data?.str("inchi"),
            smiles = data?.str("smiles")
        )

        "subcellular_location" -> OntologyTerm.SubcellularLocation(
            id = termId,
            title = data?.str("location_identifier") ?: display,
            accession = data?.str("accession") ?: value,
            definition = data?.str("definition") ?: description,
            synonyms = data?.str("synonyms"),
            topology = data?.str("topology_identifier"),
            orientation = data?.str("orientation_identifier")
        )

        else -> OntologyTerm.Simple(
            id = termId,
            typeKey = typeKey,
            title = display,
            accession = data?.str("accession") ?: value,
            definition = description,
            synonyms = data?.str("synonyms"),
            badge = data?.str("term_type")
        )
    }
}
