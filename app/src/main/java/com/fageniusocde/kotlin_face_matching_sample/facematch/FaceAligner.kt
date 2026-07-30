package com.fageniusocde.kotlin_face_matching_sample.facematch

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Détection de visage (ML Kit, mode accurate + landmarks) et alignement par
 * les yeux selon le gabarit canonique ArcFace 112x112 — portage fidèle de
 * alignFaceByEyes (Flutter, lib/services/face_embedding_service.dart).
 */
object FaceAligner {

    private const val EYE_DIST_RATIO = 0.314618f
    private const val MID_X_RATIO = 0.5f
    private const val MID_Y_RATIO = 0.461574f

    private val detector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setMinFaceSize(0.08f)
            .build()
        FaceDetection.getClient(options)
    }

    /** Détecte le plus grand visage d'une image. Null si aucun visage trouvé. */
    suspend fun detectLargestFace(bitmap: Bitmap): Face? {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val faces = suspendCancellableCoroutine { cont ->
            detector.process(inputImage)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        if (faces.isEmpty()) return null
        return faces.maxByOrNull { it.boundingBox.width().toLong() * it.boundingBox.height().toLong() }
    }

    /**
     * Aligne un visage à partir de la position des deux yeux (gabarit ArcFace
     * 112x112 : distance inter-oculaire ≈ 0.314618 de la taille du crop,
     * milieu des yeux à x≈0.5 / y≈0.461574). Retourne null si les yeux sont
     * trop proches (détection aberrante).
     */
    fun alignFaceByEyes(original: Bitmap, eyeA: PointF, eyeB: PointF): Bitmap? {
        val eyeDist = hypot((eyeB.x - eyeA.x).toDouble(), (eyeB.y - eyeA.y).toDouble()).toFloat()
        if (eyeDist < 1f) return null

        val midX = (eyeA.x + eyeB.x) / 2f
        val midY = (eyeA.y + eyeB.y) / 2f
        val cropSize = eyeDist / EYE_DIST_RATIO

        var left = midX - cropSize * MID_X_RATIO
        var top = midY - cropSize * MID_Y_RATIO
        var right = left + cropSize
        var bottom = top + cropSize

        if (left < 0) { right -= left; left = 0f }
        if (top < 0) { bottom -= top; top = 0f }
        if (right > original.width) { left -= (right - original.width); right = original.width.toFloat() }
        if (bottom > original.height) { top -= (bottom - original.height); bottom = original.height.toFloat() }
        left = left.coerceIn(0f, original.width - 1f)
        top = top.coerceIn(0f, original.height - 1f)
        right = right.coerceIn(1f, original.width.toFloat())
        bottom = bottom.coerceIn(1f, original.height.toFloat())

        val x = left.toInt()
        val y = top.toInt()
        val w = (right - left).toInt().coerceIn(1, original.width - x)
        val h = (bottom - top).toInt().coerceIn(1, original.height - y)

        var cropped = Bitmap.createBitmap(original, x, y, w, h)

        // Angle réel du vecteur eyeA->eyeB — plus fiable que l'angle de tête
        // ML Kit (headEulerAngleZ), qui peut diverger de quelques degrés.
        val eyeAngleDegrees = Math.toDegrees(
            atan2((eyeB.y - eyeA.y).toDouble(), (eyeB.x - eyeA.x).toDouble())
        )

        if (kotlin.math.abs(eyeAngleDegrees) >= 1.0) {
            // Padding par réplication de bords avant rotation : élimine les
            // coins noirs sans dépendre d'une région élargie qui peut être
            // tronquée par les bords de l'image source.
            val padW = (cropped.width * 1.5f).roundToInt()
            val padH = (cropped.height * 1.5f).roundToInt()
            val offsetX = (padW - cropped.width) / 2
            val offsetY = (padH - cropped.height) / 2

            val srcPixels = IntArray(cropped.width * cropped.height)
            cropped.getPixels(srcPixels, 0, cropped.width, 0, 0, cropped.width, cropped.height)
            val paddedPixels = IntArray(padW * padH)
            for (py in 0 until padH) {
                val sy = (py - offsetY).coerceIn(0, cropped.height - 1)
                for (px in 0 until padW) {
                    val sx = (px - offsetX).coerceIn(0, cropped.width - 1)
                    paddedPixels[py * padW + px] = srcPixels[sy * cropped.width + sx]
                }
            }
            val padded = Bitmap.createBitmap(paddedPixels, padW, padH, Bitmap.Config.ARGB_8888)

            val rotateMatrix = Matrix().apply { postRotate(-eyeAngleDegrees.toFloat()) }
            val rotated = Bitmap.createBitmap(padded, 0, 0, padW, padH, rotateMatrix, true)

            val cx = rotated.width / 2
            val cy = rotated.height / 2
            val cropX = (cx - w / 2).coerceIn(0, max(0, rotated.width - w))
            val cropY = (cy - h / 2).coerceIn(0, max(0, rotated.height - h))
            val finalW = w.coerceIn(1, rotated.width - cropX)
            val finalH = h.coerceIn(1, rotated.height - cropY)
            cropped = Bitmap.createBitmap(rotated, cropX, cropY, finalW, finalH)
        }

        return cropped
    }

    /** Repli simple si les landmarks des yeux sont absents : crop carré centré sur le visage détecté. */
    fun fallbackSquareCrop(original: Bitmap, face: Face, margin: Float = 0.2f): Bitmap {
        val box = face.boundingBox
        val cx = box.exactCenterX()
        val cy = box.exactCenterY()
        val side = max(box.width(), box.height()) * (1f + margin)
        var left = cx - side / 2
        var top = cy - side / 2
        var right = left + side
        var bottom = top + side
        if (left < 0) { right -= left; left = 0f }
        if (top < 0) { bottom -= top; top = 0f }
        if (right > original.width) { left -= (right - original.width); right = original.width.toFloat() }
        if (bottom > original.height) { top -= (bottom - original.height); bottom = original.height.toFloat() }
        left = left.coerceIn(0f, original.width - 1f)
        top = top.coerceIn(0f, original.height - 1f)
        right = right.coerceIn(1f, original.width.toFloat())
        bottom = bottom.coerceIn(1f, original.height.toFloat())
        val x = left.toInt()
        val y = top.toInt()
        val w = (right - left).toInt().coerceIn(1, original.width - x)
        val h = (bottom - top).toInt().coerceIn(1, original.height - y)
        return Bitmap.createBitmap(original, x, y, w, h)
    }

    fun eyePoints(face: Face): Pair<PointF, PointF>? {
        val left = face.getLandmark(FaceLandmark.LEFT_EYE)?.position ?: return null
        val right = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position ?: return null
        return left to right
    }
}
