package com.fageniusocde.kotlin_face_matching_sample.common

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Crée un Uri (via FileProvider) où l'appli Caméra système écrira la photo pleine résolution. */
fun createCaptureUri(context: Context): Uri {
    val imagesDir = File(context.cacheDir, "images").apply { mkdirs() }
    val file = File.createTempFile("capture_", ".jpg", imagesDir)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
