package com.fageniusocde.kotlin_face_matching_sample.ocr

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fageniusocde.kotlin_face_matching_sample.common.PhotoSlot
import com.fageniusocde.kotlin_face_matching_sample.common.createCaptureUri
import com.fageniusocde.kotlin_face_matching_sample.facematch.BitmapUtils
import kotlinx.coroutines.launch

@Composable
fun OcrScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var documentType by remember { mutableStateOf(DocumentType.CNI) }
    var rectoBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var versoBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSlot by remember { mutableStateOf(1) }

    var isProcessing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<DocumentScanResult?>(null) }
    var showRawText by remember { mutableStateOf(false) }

    fun resetPhotosFor(type: DocumentType) {
        documentType = type
        rectoBitmap = null
        versoBitmap = null
        result = null
    }

    fun onImagePicked(uri: Uri?, slot: Int) {
        if (uri == null) return
        val bmp = BitmapUtils.loadUprightBitmap(context, uri) ?: return
        if (slot == 1) rectoBitmap = bmp else versoBitmap = bmp
        result = null
    }

    val galleryLauncher1 = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> onImagePicked(uri, 1) }
    val galleryLauncher2 = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> onImagePicked(uri, 2) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success -> if (success) onImagePicked(pendingCaptureUri, pendingSlot) }

    fun launchCamera(slot: Int) {
        val uri = createCaptureUri(context)
        pendingCaptureUri = uri
        pendingSlot = slot
        cameraLauncher.launch(uri)
    }

    val canScan = when (documentType) {
        DocumentType.CNI -> rectoBitmap != null // verso optionnel
        DocumentType.PASSPORT -> rectoBitmap != null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("OCR pièce d'identité", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = documentType == DocumentType.CNI,
                onClick = { resetPhotosFor(DocumentType.CNI) },
                label = { Text("CNI") },
            )
            FilterChip(
                selected = documentType == DocumentType.PASSPORT,
                onClick = { resetPhotosFor(DocumentType.PASSPORT) },
                label = { Text("Passeport") },
            )
        }
        Spacer(modifier = Modifier.height(16.dp))

        when (documentType) {
            DocumentType.CNI -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PhotoSlot(
                        modifier = Modifier.weight(1f),
                        label = "Recto",
                        bitmap = rectoBitmap,
                        onCamera = { launchCamera(1) },
                        onGallery = {
                            galleryLauncher1.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    )
                    PhotoSlot(
                        modifier = Modifier.weight(1f),
                        label = "Verso (optionnel)",
                        bitmap = versoBitmap,
                        onCamera = { launchCamera(2) },
                        onGallery = {
                            galleryLauncher2.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    )
                }
            }
            DocumentType.PASSPORT -> {
                PhotoSlot(
                    modifier = Modifier.fillMaxWidth(),
                    label = "Page bio-data (photo + MRZ)",
                    bitmap = rectoBitmap,
                    onCamera = { launchCamera(1) },
                    onGallery = {
                        galleryLauncher1.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            enabled = canScan && !isProcessing,
            onClick = {
                val recto = rectoBitmap ?: return@Button
                isProcessing = true
                result = null
                scope.launch {
                    result = when (documentType) {
                        DocumentType.CNI -> DocumentScanner.scanCni(recto, versoBitmap)
                        DocumentType.PASSPORT -> DocumentScanner.scanPassport(recto)
                    }
                    isProcessing = false
                }
            },
        ) {
            Text("Scanner")
        }

        Spacer(modifier = Modifier.height(24.dp))

        if (isProcessing) {
            CircularProgressIndicator()
        }

        result?.let { OcrResultView(it, showRawText, onToggleRawText = { showRawText = !showRawText }) }
    }
}

@Composable
private fun OcrResultView(result: DocumentScanResult, showRawText: Boolean, onToggleRawText: () -> Unit) {
    when (result) {
        is DocumentScanResult.Success -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "✅ Document reconnu",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFF1B5E20),
                )
                Spacer(modifier = Modifier.height(12.dp))
                FieldRow("Nom", result.fields.surname)
                FieldRow("Prénoms", result.fields.givenNames)
                FieldRow("N° document", result.fields.documentNumber)
                FieldRow("Date de naissance", result.fields.dateOfBirth)
                FieldRow("Lieu de naissance", result.fields.placeOfBirth)
                FieldRow("Date d'expiration", result.fields.dateOfExpiry)
                FieldRow("Nationalité", result.fields.nationality)
                FieldRow("Sexe", result.fields.sex)
                FieldRow("État émetteur", result.fields.issuingState)
                result.fields.mrzValid?.let {
                    FieldRow("MRZ", if (it) "checksum valide" else "checksum invalide (illisible)")
                }
                result.fields.nameConsistent?.let {
                    FieldRow(
                        "Cohérence recto/MRZ",
                        if (it) "cohérent" else "non concluant (informatif, ne bloque pas)",
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onToggleRawText) {
                    Text(if (showRawText) "Masquer le texte OCR brut" else "Voir le texte OCR brut")
                }
                if (showRawText) {
                    HorizontalDivider()
                    Text(
                        result.rawText,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
        is DocumentScanResult.StructureRejected -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "❌ Structure du document non reconnue (${result.side})",
                    color = Color.Red,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "La photo ne correspond pas à ce qui est attendu pour ce type/côté de document. Réessayez avec une image plus nette.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onToggleRawText) {
                    Text(if (showRawText) "Masquer le texte OCR brut" else "Voir le texte OCR brut")
                }
                if (showRawText) {
                    Text(result.rawText, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        is DocumentScanResult.Error -> {
            Text("Erreur : ${result.message}", color = Color.Red)
        }
    }
}

@Composable
private fun FieldRow(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Text(
            "$label : ",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray,
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
