package com.fageniusocde.kotlin_face_matching_sample.ocr

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object DocumentScanner {

    /**
     * CNI : recto obligatoire (photo + infos), verso optionnel (MRZ). Le
     * recto doit passer la validation structurelle pour être accepté — ça
     * bloque vraiment, contrairement au cross-check de noms ci-dessous.
     */
    suspend fun scanCni(rectoBitmap: Bitmap, versoBitmap: Bitmap?): DocumentScanResult {
        return withContext(Dispatchers.Default) {
            try {
                val rectoText = TextRecognizerService.recognize(rectoBitmap)
                if (!CniValidator.validateRecto(rectoText)) {
                    return@withContext DocumentScanResult.StructureRejected("recto", rectoText)
                }

                var fields = CniValidator.extractRectoFields(rectoText)
                var combinedRawText = rectoText

                if (versoBitmap != null) {
                    val versoText = TextRecognizerService.recognize(versoBitmap)
                    combinedRawText += "\n\n--- verso ---\n$versoText"

                    if (!CniValidator.validateVerso(versoText)) {
                        return@withContext DocumentScanResult.StructureRejected("verso", versoText)
                    }

                    val mrz = MrzTd1Parser.tryParse(versoText)
                    if (mrz != null) {
                        // Cross-check nom recto vs MRZ — informatif seulement (fail-open),
                        // même comportement que SunuID : un MRZ illisible ou un nom qui ne
                        // matche pas n'empêche pas la validation, déjà garantie par la
                        // structure des deux côtés.
                        val nameConsistent = fields.surname?.let { rectoSurname ->
                            rectoSurname.uppercase().contains(mrz.surname.uppercase()) ||
                                mrz.surname.uppercase().contains(rectoSurname.uppercase())
                        } ?: true

                        fields = fields.copy(
                            documentNumber = fields.documentNumber ?: mrz.documentNumber,
                            dateOfBirth = fields.dateOfBirth ?: mrz.dateOfBirth,
                            dateOfExpiry = fields.dateOfExpiry ?: mrz.dateOfExpiry,
                            nationality = mrz.nationality.ifBlank { fields.nationality },
                            sex = fields.sex ?: mrz.sex,
                            mrzValid = mrz.checksumValid,
                            nameConsistent = nameConsistent,
                        )
                    }
                }

                DocumentScanResult.Success(fields, combinedRawText)
            } catch (e: Exception) {
                DocumentScanResult.Error(e.message ?: e.toString())
            }
        }
    }

    /** Passeport : une seule photo (page bio-data), le MRZ TD3 est la source de vérité. */
    suspend fun scanPassport(bitmap: Bitmap): DocumentScanResult {
        return withContext(Dispatchers.Default) {
            try {
                val rawText = TextRecognizerService.recognize(bitmap)
                if (!PassportValidator.validate(rawText)) {
                    return@withContext DocumentScanResult.StructureRejected("passeport", rawText)
                }

                val mrz = MrzTd3Parser.tryParse(rawText)
                val fields = if (mrz != null) {
                    DocumentFields(
                        documentType = DocumentType.PASSPORT,
                        surname = mrz.surname,
                        givenNames = mrz.givenNames,
                        documentNumber = mrz.documentNumber,
                        dateOfBirth = mrz.dateOfBirth,
                        dateOfExpiry = mrz.dateOfExpiry,
                        nationality = mrz.nationality,
                        sex = mrz.sex,
                        issuingState = mrz.issuingState,
                        mrzValid = mrz.checksumValid,
                    )
                } else {
                    // MRZ illisible mais mots-clés passeport détectés : on affiche
                    // ce qu'on peut sans champs structurés.
                    DocumentFields(documentType = DocumentType.PASSPORT)
                }

                DocumentScanResult.Success(fields, rawText)
            } catch (e: Exception) {
                DocumentScanResult.Error(e.message ?: e.toString())
            }
        }
    }
}
