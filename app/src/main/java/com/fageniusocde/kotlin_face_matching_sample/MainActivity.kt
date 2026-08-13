package com.fageniusocde.kotlin_face_matching_sample

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.fageniusocde.kotlin_face_matching_sample.common.PhotoSlot
import com.fageniusocde.kotlin_face_matching_sample.common.createCaptureUri
import com.fageniusocde.kotlin_face_matching_sample.facematch.BitmapUtils
import com.fageniusocde.kotlin_face_matching_sample.facematch.FaceMatchResult
import com.fageniusocde.kotlin_face_matching_sample.facematch.FaceMatcher
import com.fageniusocde.kotlin_face_matching_sample.ocr.OcrScreen
import com.fageniusocde.kotlin_face_matching_sample.ui.theme.KotlinfacematchingsampleTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KotlinfacematchingsampleTheme {
                AppRoot()
            }
        }
    }
}

@Composable
fun AppRoot() {
    var tabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("Face Matching", "OCR pièce d'identité")

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            TabRow(selectedTabIndex = tabIndex) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = tabIndex == index,
                        onClick = { tabIndex = index },
                        text = { Text(title) },
                    )
                }
            }
            when (tabIndex) {
                0 -> FaceMatchScreen(modifier = Modifier.fillMaxSize())
                1 -> OcrScreen(modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
fun FaceMatchScreen(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    var bitmapA by remember { mutableStateOf<Bitmap?>(null) }
    var bitmapB by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSlot by remember { mutableStateOf(0) }

    var isProcessing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<FaceMatchResult?>(null) }

    fun onImagePicked(uri: Uri?, slot: Int) {
        if (uri == null) return
        val bmp = BitmapUtils.loadUprightBitmap(context, uri) ?: return
        if (slot == 1) bitmapA = bmp else bitmapB = bmp
        result = null
    }

    val galleryLauncherA = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> onImagePicked(uri, 1) }
    val galleryLauncherB = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> onImagePicked(uri, 2) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        if (success) onImagePicked(pendingCaptureUri, pendingSlot)
    }

    fun launchCamera(slot: Int) {
        val uri = createCaptureUri(context)
        pendingCaptureUri = uri
        pendingSlot = slot
        cameraLauncher.launch(uri)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Comparer deux photos de visage",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PhotoSlot(
                modifier = Modifier.weight(1f),
                label = "Photo 1",
                bitmap = bitmapA,
                onCamera = { launchCamera(1) },
                onGallery = {
                    galleryLauncherA.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly,
                        ),
                    )
                },
            )
            PhotoSlot(
                modifier = Modifier.weight(1f),
                label = "Photo 2",
                bitmap = bitmapB,
                onCamera = { launchCamera(2) },
                onGallery = {
                    galleryLauncherB.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly,
                        ),
                    )
                },
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            enabled = bitmapA != null && bitmapB != null && !isProcessing,
            onClick = {
                val a = bitmapA ?: return@Button
                val b = bitmapB ?: return@Button
                isProcessing = true
                result = null
                scope.launch {
                    result = FaceMatcher.compare(context, a, b)
                    isProcessing = false
                }
            },
        ) {
            Text("Comparer")
        }

        Spacer(modifier = Modifier.height(24.dp))

        if (isProcessing) {
            CircularProgressIndicator()
        }

        result?.let { ResultView(it) }
    }
}

@Composable
private fun ResultView(result: FaceMatchResult) {
    when (result) {
        is FaceMatchResult.Success -> {
            val color = if (result.isMatch) Color(0xFF1B5E20) else Color.Red
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (result.isMatch) "MÊME PERSONNE" else "PERSONNES DIFFÉRENTES",
                    style = MaterialTheme.typography.titleMedium,
                    color = color,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text("Cosine brut : ${"%.4f".format(result.cosine)}", color = color)
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(
                        bitmap = result.alignedA.asImageBitmap(),
                        contentDescription = "Visage 1 aligné",
                        modifier = Modifier.size(96.dp).border(1.dp, color),
                    )
                    Image(
                        bitmap = result.alignedB.asImageBitmap(),
                        contentDescription = "Visage 2 aligné",
                        modifier = Modifier.size(96.dp).border(1.dp, color),
                    )
                }
            }
        }
        is FaceMatchResult.NoFaceDetected -> {
            val missing = when {
                !result.inFirst && !result.inSecond -> "aucune des deux photos"
                !result.inFirst -> "la photo 1"
                else -> "la photo 2"
            }
            Text("Aucun visage détecté sur $missing.", color = Color.Red)
        }
        is FaceMatchResult.ModelNotReady -> {
            Text("Modèle indisponible : ${result.message}", color = Color.Red)
        }
        is FaceMatchResult.Error -> {
            Text("Erreur : ${result.message}", color = Color.Red)
        }
    }
}
