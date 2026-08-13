package com.fageniusocde.kotlin_face_matching_sample.ocr

/**
 * Calcul du chiffre de contrôle MRZ (norme ICAO 9303), utilisé aussi bien
 * pour la CNI (format TD1) que le passeport (format TD3). Poids cycliques
 * 7-3-1, valeur des caractères : chiffres = eux-mêmes, lettres = 10-35,
 * '<' = 0.
 *
 * Aucun équivalent dans le pipeline Flutter d'origine (qui se contente
 * d'une extraction du nom par regex sans vérifier l'intégrité du MRZ) —
 * ajout ici pour une lecture MRZ plus rigoureuse.
 */
object MrzChecksum {

    private val weights = intArrayOf(7, 3, 1)

    private fun charValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'A'..'Z' -> c - 'A' + 10
        '<' -> 0
        else -> 0
    }

    /** Chiffre de contrôle attendu pour la chaîne donnée. */
    fun computeCheckDigit(field: String): Int {
        var sum = 0
        for (i in field.indices) {
            sum += charValue(field[i]) * weights[i % 3]
        }
        return sum % 10
    }

    /** Vrai si [field] est suivi de son bon chiffre de contrôle dans [checkDigitChar]. */
    fun isValid(field: String, checkDigitChar: Char): Boolean {
        val expected = computeCheckDigit(field)
        val actual = checkDigitChar.digitToIntOrNull() ?: return checkDigitChar == '<' && field.isBlank()
        return expected == actual
    }
}
