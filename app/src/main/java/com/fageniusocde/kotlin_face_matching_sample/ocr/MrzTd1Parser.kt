package com.fageniusocde.kotlin_face_matching_sample.ocr

/** Données extraites du MRZ format TD1 (carte d'identité — 3 lignes de 30 caractères). */
data class Td1MrzData(
    val documentNumber: String,
    val nationality: String,
    val dateOfBirth: String, // YYMMDD
    val sex: String,
    val dateOfExpiry: String, // YYMMDD
    val surname: String,
    val givenNames: String,
    val checksumValid: Boolean,
)

/**
 * Parseur MRZ TD1 (ICAO 9303), utilisé par la CNI CEDEAO (verso). Recherche
 * dans le texte OCR brut trois lignes consécutives de ~30 caractères
 * composées uniquement de [A-Z0-9<], puis découpe positionnellement.
 *
 * Layout TD1 :
 *  L1 [0]      type document ('I')
 *     [1]      sous-type
 *     [2-4]    pays émetteur (3)
 *     [5-13]   numéro de document (9)
 *     [14]     chiffre de contrôle numéro
 *     [15-29]  données optionnelles
 *  L2 [0-5]    date de naissance YYMMDD
 *     [6]      chiffre de contrôle
 *     [7]      sexe (M/F/<)
 *     [8-13]   date d'expiration YYMMDD
 *     [14]     chiffre de contrôle
 *     [15-17]  nationalité (3)
 *     [18-28]  données optionnelles
 *     [29]     chiffre de contrôle composite
 *  L3 [0-29]   NOM<<PRENOMS<<<<<<<<<<<<<<<< (30)
 */
object MrzTd1Parser {

    private const val LINE_LENGTH = 30
    private val mrzCharRegex = Regex("^[A-Z0-9<]+$")

    fun tryParse(rawText: String): Td1MrzData? {
        val candidates = extractMrzLikeLines(rawText, targetLength = LINE_LENGTH)
        if (candidates.size < 3) return null

        // Cherche 3 lignes consécutives dont la 3e contient le séparateur de nom "<<".
        for (i in 0..candidates.size - 3) {
            val l3 = candidates[i + 2]
            if (l3.contains("<<")) {
                return parseLines(candidates[i], candidates[i + 1], l3)
            }
        }
        return null
    }

    private fun parseLines(l1: String, l2: String, l3: String): Td1MrzData? {
        if (l1.length < LINE_LENGTH || l2.length < LINE_LENGTH || l3.length < LINE_LENGTH) return null

        val documentNumber = l1.substring(5, 14).trimEnd('<')
        val docNumberCheckValid = MrzChecksum.isValid(l1.substring(5, 14), l1[14])

        val dateOfBirth = l2.substring(0, 6)
        val dobCheckValid = MrzChecksum.isValid(dateOfBirth, l2[6])
        val sex = l2[7].toString()
        val dateOfExpiry = l2.substring(8, 14)
        val doeCheckValid = MrzChecksum.isValid(dateOfExpiry, l2[14])
        val nationality = l2.substring(15, 18).trimEnd('<')

        val nameParts = l3.split("<<")
        val surname = nameParts.getOrNull(0)?.replace('<', ' ')?.trim().orEmpty()
        val givenNames = nameParts.getOrNull(1)?.replace('<', ' ')?.trim().orEmpty()

        return Td1MrzData(
            documentNumber = documentNumber,
            nationality = nationality,
            dateOfBirth = dateOfBirth,
            sex = sex,
            dateOfExpiry = dateOfExpiry,
            surname = surname,
            givenNames = givenNames,
            checksumValid = docNumberCheckValid && dobCheckValid && doeCheckValid,
        )
    }

    /** Repère les lignes du texte OCR qui ressemblent à une ligne MRZ, normalisées à [targetLength]. */
    fun extractMrzLikeLines(rawText: String, targetLength: Int): List<String> {
        return rawText.lines()
            .map { it.replace(" ", "").uppercase() }
            .filter { it.length in (targetLength - 4)..(targetLength + 4) && mrzCharRegex.matches(it) }
            .map { line ->
                when {
                    line.length == targetLength -> line
                    line.length > targetLength -> line.substring(0, targetLength)
                    else -> line.padEnd(targetLength, '<')
                }
            }
    }
}
