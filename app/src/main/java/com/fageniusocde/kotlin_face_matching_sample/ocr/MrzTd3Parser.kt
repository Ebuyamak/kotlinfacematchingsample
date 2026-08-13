package com.fageniusocde.kotlin_face_matching_sample.ocr

/** Données extraites du MRZ format TD3 (passeport — 2 lignes de 44 caractères). */
data class Td3MrzData(
    val issuingState: String,
    val surname: String,
    val givenNames: String,
    val documentNumber: String,
    val nationality: String,
    val dateOfBirth: String, // YYMMDD
    val sex: String,
    val dateOfExpiry: String, // YYMMDD
    val checksumValid: Boolean,
)

/**
 * Parseur MRZ TD3 (ICAO 9303), format passeport standard. Aucun équivalent
 * dans le pipeline SunuID d'origine (CNI uniquement) — implémentation neuve
 * suivant strictement la norme.
 *
 * Layout TD3 :
 *  L1 [0]      'P'
 *     [1]      sous-type
 *     [2-4]    pays émetteur (3)
 *     [5-43]   NOM<<PRENOMS<<<<<<<<<<<<<<<<<<<<<<<<<<< (39)
 *  L2 [0-8]    numéro de document (9)
 *     [9]      chiffre de contrôle numéro
 *     [10-12]  nationalité (3)
 *     [13-18]  date de naissance YYMMDD
 *     [19]     chiffre de contrôle
 *     [20]     sexe (M/F/<)
 *     [21-26]  date d'expiration YYMMDD
 *     [27]     chiffre de contrôle
 *     [28-41]  numéro personnel optionnel (14)
 *     [42]     chiffre de contrôle numéro personnel (peut être '<')
 *     [43]     chiffre de contrôle composite
 */
object MrzTd3Parser {

    private const val LINE_LENGTH = 44

    fun tryParse(rawText: String): Td3MrzData? {
        val candidates = MrzTd1Parser.extractMrzLikeLines(rawText, targetLength = LINE_LENGTH)
        for (i in 0 until candidates.size - 1) {
            val l1 = candidates[i]
            val l2 = candidates[i + 1]
            if (l1.startsWith("P") && l1.contains("<<")) {
                return parseLines(l1, l2)
            }
        }
        return null
    }

    private fun parseLines(l1: String, l2: String): Td3MrzData? {
        if (l1.length < LINE_LENGTH || l2.length < LINE_LENGTH) return null

        val issuingState = l1.substring(2, 5).trimEnd('<')
        val nameParts = l1.substring(5, 44).split("<<")
        val surname = nameParts.getOrNull(0)?.replace('<', ' ')?.trim().orEmpty()
        val givenNames = nameParts.getOrNull(1)?.replace('<', ' ')?.trim().orEmpty()

        val documentNumber = l2.substring(0, 9).trimEnd('<')
        val docNumberCheckValid = MrzChecksum.isValid(l2.substring(0, 9), l2[9])

        val nationality = l2.substring(10, 13).trimEnd('<')
        val dateOfBirth = l2.substring(13, 19)
        val dobCheckValid = MrzChecksum.isValid(dateOfBirth, l2[19])
        val sex = l2[20].toString()
        val dateOfExpiry = l2.substring(21, 27)
        val doeCheckValid = MrzChecksum.isValid(dateOfExpiry, l2[27])

        return Td3MrzData(
            issuingState = issuingState,
            surname = surname,
            givenNames = givenNames,
            documentNumber = documentNumber,
            nationality = nationality,
            dateOfBirth = dateOfBirth,
            sex = sex,
            dateOfExpiry = dateOfExpiry,
            checksumValid = docNumberCheckValid && dobCheckValid && doeCheckValid,
        )
    }
}
