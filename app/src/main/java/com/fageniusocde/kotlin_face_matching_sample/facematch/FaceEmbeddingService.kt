package com.fageniusocde.kotlin_face_matching_sample.facematch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.sqrt

/**
 * Calcule un embedding facial via le modèle ArcFace w600k_mbf (TFLite).
 * Portage fidèle de FaceEmbeddingService (Flutter) : entrée 112x112x3 float32
 * normalisée [-1, 1], sortie 512-D, flip-augmentation (chaque visage est
 * embeddé brut + en miroir horizontal, les deux vecteurs L2-normalisés
 * individuellement puis sommés et renormalisés).
 */
object FaceEmbeddingService {
    private const val MODEL_NAME = "w600k_mbf_float32.tflite"
    private const val INPUT_SIZE = 112
    private const val OUTPUT_SIZE = 512

    private var interpreter: Interpreter? = null

    val isReady: Boolean get() = interpreter != null

    fun init(context: Context) {
        if (isReady) return
        val assetFileDescriptor = context.assets.openFd(MODEL_NAME)
        val inputStream = FileInputStream(assetFileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        val modelBuffer: MappedByteBuffer = fileChannel.map(
            FileChannel.MapMode.READ_ONLY,
            assetFileDescriptor.startOffset,
            assetFileDescriptor.declaredLength,
        )
        val options = Interpreter.Options().apply { numThreads = 2 }
        interpreter = Interpreter(modelBuffer, options)
    }

    /** Calcule les embeddings (avec flip-augmentation) d'une paire de visages alignés. */
    fun embedPair(faceA: Bitmap, faceB: Bitmap): Pair<FloatArray, FloatArray>? {
        val interp = interpreter ?: return null
        val embA = embedWithFlipAugmentation(interp, faceA)
        val embB = embedWithFlipAugmentation(interp, faceB)
        return embA to embB
    }

    private fun embedWithFlipAugmentation(interpreter: Interpreter, face: Bitmap): FloatArray {
        val resized = Bitmap.createScaledBitmap(face, INPUT_SIZE, INPUT_SIZE, true)
        val embRaw = runInference(interpreter, resized)

        val flipMatrix = Matrix().apply { preScale(-1f, 1f) }
        val flipped = Bitmap.createBitmap(resized, 0, 0, resized.width, resized.height, flipMatrix, true)
        val embFlipped = runInference(interpreter, flipped)

        l2Normalize(embRaw)
        l2Normalize(embFlipped)
        val combined = FloatArray(OUTPUT_SIZE) { i -> embRaw[i] + embFlipped[i] }
        l2Normalize(combined)
        return combined
    }

    private fun runInference(interpreter: Interpreter, resizedFace: Bitmap): FloatArray {
        val input = buildInputPlane(resizedFace)
        val output = arrayOf(FloatArray(OUTPUT_SIZE))
        interpreter.run(input, output)
        return output[0]
    }

    /** Image 112x112 déjà redimensionnée -> plan [1][112][112][3] normalisé [-1, 1]. */
    private fun buildInputPlane(resizedFace: Bitmap): Array<Array<Array<FloatArray>>> {
        val plane = Array(1) {
            Array(INPUT_SIZE) { y ->
                Array(INPUT_SIZE) { x ->
                    val pixel = resizedFace.getPixel(x, y)
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    floatArrayOf(
                        (r / 127.5f) - 1.0f,
                        (g / 127.5f) - 1.0f,
                        (b / 127.5f) - 1.0f,
                    )
                }
            }
        }
        return plane
    }

    private fun l2Normalize(v: FloatArray) {
        var sumSquares = 0.0
        for (x in v) sumSquares += x.toDouble() * x.toDouble()
        val n = sqrt(sumSquares).toFloat()
        if (n > 0f) {
            for (i in v.indices) v[i] = v[i] / n
        }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        val len = minOf(a.size, b.size)
        for (i in 0 until len) {
            dot += a[i].toDouble() * b[i].toDouble()
            na += a[i].toDouble() * a[i].toDouble()
            nb += b[i].toDouble() * b[i].toDouble()
        }
        val denom = sqrt(na) * sqrt(nb)
        return if (denom > 0) (dot / denom).toFloat().coerceIn(-1f, 1f) else 0f
    }
}
