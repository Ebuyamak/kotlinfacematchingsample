package com.fageniusocde.kotlin_face_matching_sample.facematch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.InputStream

/** Décodage + correction d'orientation EXIF (équivalent de img.bakeOrientation côté Dart). */
object BitmapUtils {

    fun loadUprightBitmap(context: Context, uri: Uri): Bitmap? {
        val bitmap = openStream(context, uri) { BitmapFactory.decodeStream(it) } ?: return null
        val rotationDegrees = openStream(context, uri) { readExifRotationDegrees(it) } ?: 0
        if (rotationDegrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun <T> openStream(context: Context, uri: Uri, block: (InputStream) -> T?): T? {
        return context.contentResolver.openInputStream(uri)?.use(block)
    }

    private fun readExifRotationDegrees(input: InputStream): Int {
        val exif = ExifInterface(input)
        return when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }

    /** Niveaux de gris — mêmes coefficients que img.grayscale (Dart) : 0.299R + 0.587G + 0.114B. */
    fun toGrayscale(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = (p shr 24) and 0xFF
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val lum = (0.299 * r + 0.587 * g + 0.114 * b).toInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (lum shl 16) or (lum shl 8) or lum
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}
