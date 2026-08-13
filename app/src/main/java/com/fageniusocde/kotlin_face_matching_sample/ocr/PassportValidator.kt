package com.fageniusocde.kotlin_face_matching_sample.ocr

/**
 * Validation structurelle pour la page bio-data d'un passeport. Pas
 * d'équivalent côté SunuID (CNI uniquement) — le critère principal et
 * fiable est la présence d'un MRZ TD3 valide, complété par un repli sur
 * mots-clés si le MRZ est illisible.
 */
object PassportValidator {

    fun validate(rawText: String): Boolean {
        val mrz = MrzTd3Parser.tryParse(rawText)
        if (mrz != null) return true

        // Repli si le MRZ n'a pas pu être découpé (photo de mauvaise qualité) :
        // au moins un mot-clé de page passeport, avec tolérance au bruit OCR.
        return FuzzyMatch.containsWithTolerance(rawText, "PASSPORT", threshold = 0.6) ||
            FuzzyMatch.containsWithTolerance(rawText, "PASSEPORT", threshold = 0.6)
    }
}
