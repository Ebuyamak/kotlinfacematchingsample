package com.fageniusocde.kotlin_face_matching_sample.ocr

/**
 * Correspondance floue texte OCR — outil générique réutilisable (pas
 * spécifique à un type de document). Portage consolidé de la logique
 * validée dans SunuID (Flutter) : distance de Levenshtein pour tolérer
 * les fautes de reconnaissance OCR.
 *
 * Volontairement plus stricte que l'original sur un point : la version
 * Flutter avait un palier de repli "sous-chaîne partielle >= 4 caractères,
 * seuil de similarité 0.0" qui matchait quasiment n'importe quel fragment
 * du terme recherché — ça a produit un vrai faux positif en prod (un verso
 * de CNI accepté comme "autre type de document"). Ce palier n'est pas
 * repris ici.
 */
object FuzzyMatch {

    /** Distance de Levenshtein classique (nombre d'éditions pour passer de a à b). */
    fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var previousRow = IntArray(b.length + 1) { it }
        var currentRow = IntArray(b.length + 1)

        for (i in a.indices) {
            currentRow[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                currentRow[j + 1] = minOf(
                    currentRow[j] + 1,
                    previousRow[j + 1] + 1,
                    previousRow[j] + cost,
                )
            }
            val tmp = previousRow
            previousRow = currentRow
            currentRow = tmp
        }
        return previousRow[b.length]
    }

    /** Similarité normalisée [0, 1] : 1 = identique, 0 = complètement différent. */
    fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val s1 = a.uppercase()
        val s2 = b.uppercase()
        if (s1 == s2) return 1.0
        val distance = levenshteinDistance(s1, s2)
        val maxLength = maxOf(s1.length, s2.length)
        return 1.0 - (distance.toDouble() / maxLength)
    }

    /**
     * Vrai si [term] est présent dans [text] soit exactement, soit avec une
     * tolérance aux fautes OCR (par mot, ou par proportion de mots pour les
     * termes multi-mots). [threshold] : similarité minimale par mot (0.7
     * par défaut, comme la version validée en prod).
     */
    fun containsWithTolerance(text: String, term: String, threshold: Double = 0.7): Boolean {
        val upperText = text.uppercase()
        val upperTerm = term.uppercase()

        if (upperText.contains(upperTerm)) return true

        val textWords = upperText.split(Regex("\\s+")).filter { it.length >= 3 }

        // Terme simple (un seul mot) : tolérance directe sur les mots du texte.
        if (!upperTerm.contains(' ')) {
            return textWords.any { similarity(it, upperTerm) >= threshold }
        }

        // Terme multi-mots : au moins 60% des mots significatifs du terme
        // doivent être retrouvés (avec tolérance) dans le texte.
        val termWords = upperTerm.split(' ').filter { it.length >= 3 }
        if (termWords.isEmpty()) return false
        val foundCount = termWords.count { termWord ->
            textWords.any { similarity(it, termWord) >= threshold }
        }
        return (foundCount.toDouble() / termWords.size) >= 0.6
    }
}
