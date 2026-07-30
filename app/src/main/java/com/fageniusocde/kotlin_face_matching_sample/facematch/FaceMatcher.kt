package com.fageniusocde.kotlin_face_matching_sample.facematch

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Seuil de décision validé sur le pipeline SunuID (cosine brut, embeddings L2-normés). */
private const val MATCH_THRESHOLD = 0.25f

sealed class FaceMatchResult {
    data class Success(
        val cosine: Float,
        val isMatch: Boolean,
        val alignedA: Bitmap,
        val alignedB: Bitmap,
    ) : FaceMatchResult()

    data class NoFaceDetected(val inFirst: Boolean, val inSecond: Boolean) : FaceMatchResult()
    data class ModelNotReady(val message: String) : FaceMatchResult()
    data class Error(val message: String) : FaceMatchResult()
}

object FaceMatcher {

    suspend fun compare(context: Context, bitmapA: Bitmap, bitmapB: Bitmap): FaceMatchResult {
        return withContext(Dispatchers.Default) {
            try {
                FaceEmbeddingService.init(context)
                if (!FaceEmbeddingService.isReady) {
                    return@withContext FaceMatchResult.ModelNotReady("Modèle TFLite non chargé")
                }

                val faceA = FaceAligner.detectLargestFace(bitmapA)
                val faceB = FaceAligner.detectLargestFace(bitmapB)
                if (faceA == null || faceB == null) {
                    return@withContext FaceMatchResult.NoFaceDetected(faceA != null, faceB != null)
                }

                val alignedA = alignOrFallback(bitmapA, faceA)
                val alignedB = alignOrFallback(bitmapB, faceB)

                val grayA = BitmapUtils.toGrayscale(alignedA)
                val grayB = BitmapUtils.toGrayscale(alignedB)

                val pair = FaceEmbeddingService.embedPair(grayA, grayB)
                    ?: return@withContext FaceMatchResult.ModelNotReady("Échec du calcul des embeddings")

                val cosine = FaceEmbeddingService.cosineSimilarity(pair.first, pair.second)
                FaceMatchResult.Success(
                    cosine = cosine,
                    isMatch = cosine >= MATCH_THRESHOLD,
                    alignedA = alignedA,
                    alignedB = alignedB,
                )
            } catch (e: Exception) {
                FaceMatchResult.Error(e.message ?: e.toString())
            }
        }
    }

    private fun alignOrFallback(bitmap: Bitmap, face: com.google.mlkit.vision.face.Face): Bitmap {
        val eyes = FaceAligner.eyePoints(face)
        if (eyes != null) {
            val aligned = FaceAligner.alignFaceByEyes(bitmap, eyes.first, eyes.second)
            if (aligned != null) return aligned
        }
        return FaceAligner.fallbackSquareCrop(bitmap, face)
    }
}
