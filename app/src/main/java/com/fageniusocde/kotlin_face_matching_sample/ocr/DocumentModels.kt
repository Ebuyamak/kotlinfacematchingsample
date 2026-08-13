package com.fageniusocde.kotlin_face_matching_sample.ocr

enum class DocumentType {
    CNI,
    PASSPORT,
}

/** Champs extraits d'une pièce d'identité, quel que soit son type. */
data class DocumentFields(
    val documentType: DocumentType,
    val surname: String? = null,
    val givenNames: String? = null,
    val documentNumber: String? = null,
    val dateOfBirth: String? = null,
    val placeOfBirth: String? = null,
    val dateOfExpiry: String? = null,
    val nationality: String? = null,
    val sex: String? = null,
    val issuingState: String? = null,
    val mrzValid: Boolean? = null,
    val nameConsistent: Boolean? = null,
)

sealed class DocumentScanResult {
    data class Success(val fields: DocumentFields, val rawText: String) : DocumentScanResult()

    /** Structure du document non reconnue (mauvais type, image illisible, mauvais côté). */
    data class StructureRejected(val side: String, val rawText: String) : DocumentScanResult()

    data class Error(val message: String) : DocumentScanResult()
}
