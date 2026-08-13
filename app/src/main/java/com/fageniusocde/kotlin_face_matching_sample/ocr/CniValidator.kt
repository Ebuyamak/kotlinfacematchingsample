package com.fageniusocde.kotlin_face_matching_sample.ocr

/**
 * Validation structurelle + extraction de champs pour la CNI CEDEAO
 * (Sénégal). Portage consolidé de _validateDocumentStructure /
 * _extractStructuredDataFromRecto (SunuID Flutter) : même niveau
 * d'exigence, motifs redondants regroupés.
 */
object CniValidator {

    /** Le recto DOIT contenir ces marqueurs, et ne doit PAS ressembler à un verso. */
    fun validateRecto(rawText: String): Boolean {
        val hasRepublic = FuzzyMatch.containsWithTolerance(rawText, "REPUBLIQUE DU SENEGAL", threshold = 0.6) ||
            FuzzyMatch.containsWithTolerance(rawText, "SENEGAL", threshold = 0.75)

        val hasCedeao = FuzzyMatch.containsWithTolerance(rawText, "CARTE D'IDENTITE CEDEAO", threshold = 0.5) ||
            FuzzyMatch.containsWithTolerance(rawText, "ECOWAS IDENTITY CARD", threshold = 0.5) ||
            FuzzyMatch.containsWithTolerance(rawText, "CEDEAO", threshold = 0.75)

        val hasPersonalInfo = FuzzyMatch.containsWithTolerance(rawText, "PRENOMS", threshold = 0.6) ||
            FuzzyMatch.containsWithTolerance(rawText, "NOM", threshold = 0.7) ||
            FuzzyMatch.containsWithTolerance(rawText, "DATE DE NAISSANCE", threshold = 0.5)

        val hasCardNumber = cardNumberRegexes.any { it.containsMatchIn(rawText) }

        val isNotVerso = !rawText.uppercase().contains("INFORMATIONS ELECTORALES") &&
            !rawText.uppercase().contains("NUMERO D'ELECTEUR") &&
            MrzTd1Parser.tryParse(rawText) == null

        return hasRepublic && hasCedeao && hasPersonalInfo && hasCardNumber && isNotVerso
    }

    /** Le verso DOIT contenir un MRZ TD1 valide et ne pas ressembler à un recto. */
    fun validateVerso(rawText: String): Boolean {
        val mrz = MrzTd1Parser.tryParse(rawText)
        val hasElectoral = FuzzyMatch.containsWithTolerance(rawText, "INFORMATIONS ELECTORALES", threshold = 0.5) ||
            FuzzyMatch.containsWithTolerance(rawText, "NUMERO D'ELECTEUR", threshold = 0.5)

        val isSenegaleseId = FuzzyMatch.containsWithTolerance(rawText, "REPUBLIQUE DU SENEGAL", threshold = 0.5) ||
            hasElectoral ||
            mrz != null

        val looksLikeOtherDocument = listOf(
            "CARTE GRISE", "PERMIS DE CONDUIRE", "PASSEPORT", "CARTE DE SEJOUR",
        ).any { FuzzyMatch.containsWithTolerance(rawText, it, threshold = 0.5) }

        val isNotRecto = !FuzzyMatch.containsWithTolerance(rawText, "CARTE D'IDENTITE CEDEAO", threshold = 0.5) &&
            !FuzzyMatch.containsWithTolerance(rawText, "PRENOMS", threshold = 0.6)

        return isSenegaleseId && !looksLikeOtherDocument && (mrz != null || hasElectoral) && isNotRecto
    }

    /** Extraction des champs visibles sur le recto (hors MRZ, lu séparément côté verso). */
    fun extractRectoFields(rawText: String): DocumentFields {
        val givenNames = Regex(
            "Pr[eé]nom[a-z]*\\s+([A-ZÀÂÄÉÈÊËÎÏÔÙÛÜÇ][a-zA-ZÀ-ÿ]+(?:[ \\t]+[A-ZÀÂÄÉÈÊËÎÏÔÙÛÜÇ][a-zA-ZÀ-ÿ]+)*)",
            RegexOption.IGNORE_CASE,
        ).find(rawText)?.groupValues?.get(1)?.trim()

        val surname = Regex(
            "(?<!\\w)Nom\\s+([A-ZÀÂÄÉÈÊËÎÏÔÙÛÜÇ][a-zA-ZÀ-ÿ]+)(?!\\s+de)",
            RegexOption.IGNORE_CASE,
        ).find(rawText)?.groupValues?.get(1)?.trim()

        val documentNumber = Regex("\\d{1,2}\\s+\\d{1,2}\\s+(\\d{8})\\s+(\\d{5,6})")
            .find(rawText)
            ?.let { it.groupValues[1] + it.groupValues[2] }

        val dateOfBirth = Regex("naissance\\s+(\\d{2}/\\d{2}/\\d{4})", RegexOption.IGNORE_CASE)
            .find(rawText)?.groupValues?.get(1)

        val placeOfBirth = Regex("Lieu\\s+de\\s+naissance\\s+([A-ZÀ-Ÿ][a-zA-ZÀ-ÿ\\-]+)", RegexOption.IGNORE_CASE)
            .find(rawText)?.groupValues?.get(1)?.trim()

        val dateOfExpiry = Regex("expiration\\s+(\\d{2}/\\d{2}/\\d{4})", RegexOption.IGNORE_CASE)
            .find(rawText)?.groupValues?.get(1)

        val sex = Regex("Sexe\\s+([MF])", RegexOption.IGNORE_CASE)
            .find(rawText)?.groupValues?.get(1)?.uppercase()

        return DocumentFields(
            documentType = DocumentType.CNI,
            surname = surname,
            givenNames = givenNames,
            documentNumber = documentNumber,
            dateOfBirth = dateOfBirth,
            placeOfBirth = placeOfBirth,
            dateOfExpiry = dateOfExpiry,
            sex = sex,
            nationality = "SEN",
        )
    }

    // Motifs de numéro de carte consolidés (l'original en avait 8 quasi-identiques,
    // accumulés patch après patch — ramené à 3 cas génériques réellement distincts).
    private val cardNumberRegexes = listOf(
        Regex("\\d{1,2}\\s+\\d{1,2}\\s+\\d{8}\\s+\\d{5,6}"), // format standard espacé
        Regex("\\d{8,12}"),                                    // séquence brute de chiffres
        Regex("\\d{1,2}\\s+\\d{1,2}\\s+\\d{6,8}"),             // variante longueur réduite
    )
}
