package com.fageniusocde.kotlin_face_matching_sample

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.fageniusocde.kotlin_face_matching_sample.facematch.BitmapUtils
import com.fageniusocde.kotlin_face_matching_sample.facematch.FaceMatchResult
import com.fageniusocde.kotlin_face_matching_sample.facematch.FaceMatcher
import com.fageniusocde.kotlin_face_matching_sample.ui.theme.KotlinfacematchingsampleTheme
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KotlinfacematchingsampleTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    FaceMatchScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

private fun createCaptureUri(context: Context): Uri {
    val imagesDir = File(context.cacheDir, "images").apply { mkdirs() }
    val file = File.createTempFile("capture_", ".jpg", imagesDir)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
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
            text = "Face Matching (démo)",
            style = MaterialTheme.typography.titleLarge,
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
private fun PhotoSlot(
    modifier: Modifier = Modifier,
    label: String,
    bitmap: Bitmap?,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .border(1.dp, Color.Gray, RoundedCornerShape(12.dp))
                .background(Color.LightGray.copy(alpha = 0.2f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = label,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(label, color = Color.Gray)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCamera) {
                Icon(Icons.Default.CameraAlt, contentDescription = "Caméra", modifier = Modifier.size(20.dp))
            }
            OutlinedButton(onClick = onGallery) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = "Galerie", modifier = Modifier.size(20.dp))
            }
        }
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
