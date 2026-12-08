package com.novacain.arc.runtime.blur

import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-JVM math, geometry, and CPU box-blur helpers extracted from LucentBlur.
 */
object BlurMath {
    const val WALLPAPER_DOWNSCALE = 8
    const val MAX_WALLPAPER_CACHE_ENTRIES = 3
    const val GRAIN_SIZE = 256
    const val GRAIN_SEED = 7L
    const val GRAIN_ALPHA_MAX = 70
    const val OWNER_SCALE_TOLERANCE = 0.002f
    const val OWNER_MATRIX_TOLERANCE = 0.01f

    data class CropRect(
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int,
    )

    data class BlurDimensions(
        val width: Int,
        val height: Int,
        val passRadius: Int,
    )

    /**
     * Computes Nothing launcher's visible wallpaper crop (110% fill, 5% horizontal shift, centered vertically).
     */
    fun computeNothingWallpaperCrop(
        srcWidth: Int,
        srcHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
    ): CropRect {
        require(srcWidth > 0 && srcHeight > 0) { "Source dimensions must be > 0" }
        require(screenWidth > 0 && screenHeight > 0) { "Screen dimensions must be > 0" }
        val k = max(screenWidth * 1.1f / srcWidth, screenHeight * 1.1f / srcHeight)
        val x0 = screenWidth * 0.05f
        val y0 = (srcHeight * k - screenHeight) / 2f
        val cw = (screenWidth / k).roundToInt().coerceIn(1, srcWidth)
        val ch = (screenHeight / k).roundToInt().coerceIn(1, srcHeight)
        val cx = (x0 / k).roundToInt().coerceIn(0, srcWidth - cw)
        val cy = (y0 / k).roundToInt().coerceIn(0, srcHeight - ch)
        return CropRect(cx, cy, cw, ch)
    }

    fun computeWallpaperBlurDimensions(
        screenWidth: Int,
        screenHeight: Int,
        blurRadiusPx: Int,
    ): BlurDimensions {
        val w = max(2, screenWidth / WALLPAPER_DOWNSCALE)
        val h = max(2, screenHeight / WALLPAPER_DOWNSCALE)
        val scaledRadius = max(1, blurRadiusPx / WALLPAPER_DOWNSCALE)
        val passRadius = max(1, scaledRadius / 2)
        return BlurDimensions(w, h, passRadius)
    }

    /**
     * Three-pass separable sliding-window ARGB box blur (approximates Gaussian blur).
     */
    fun boxBlur3Pass(pixels: IntArray, width: Int, height: Int, passRadius: Int) {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return
        val r = max(1, passRadius)
        val tmp = IntArray(width * height)
        for (pass in 0 until 3) {
            boxPass(pixels, tmp, width, height, r, horizontal = true)
            boxPass(tmp, pixels, width, height, r, horizontal = false)
        }
    }

    internal fun boxPass(
        input: IntArray,
        output: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        horizontal: Boolean,
    ) {
        val n = if (horizontal) width else height
        val lines = if (horizontal) height else width
        val step = if (horizontal) 1 else width
        val lineStep = if (horizontal) width else 1
        val div = 1f / (2 * radius + 1)

        for (line in 0 until lines) {
            val base = line * lineStep
            var sa = 0
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -radius..radius) {
                val clamped = i.coerceIn(0, n - 1)
                val p = input[base + clamped * step]
                sa += p ushr 24
                sr += (p shr 16) and 0xFF
                sg += (p shr 8) and 0xFF
                sb += p and 0xFF
            }
            for (i in 0 until n) {
                val a = (sa * div).roundToInt().coerceIn(0, 255)
                val r = (sr * div).roundToInt().coerceIn(0, 255)
                val g = (sg * div).roundToInt().coerceIn(0, 255)
                val b = (sb * div).roundToInt().coerceIn(0, 255)
                output[base + i * step] = (a shl 24) or (r shl 16) or (g shl 8) or b

                val pOut = input[base + (i - radius).coerceIn(0, n - 1) * step]
                val pIn = input[base + (i + radius + 1).coerceIn(0, n - 1) * step]
                sa += (pIn ushr 24) - (pOut ushr 24)
                sr += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                sg += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                sb += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }

    /**
     * Converts `(tl, tr, bl, br)` 4-corner radii into Android `Path.addRoundRect` 8-float order
     * `(tl, tl, tr, tr, br, br, bl, bl)` scaled by [scale].
     * Fixes Android's `BackgroundBlurDrawable.mRectPath` bug that swaps bottom corners.
     */
    fun toPathCornerRadii(radiiTlTrBlBr: FloatArray, scale: Float = 1f): FloatArray {
        val norm = normalizeRadii4(radiiTlTrBlBr)
        val s = if (scale > 0f) scale else 1f
        val tl = norm[0] * s
        val tr = norm[1] * s
        val bl = norm[2] * s
        val br = norm[3] * s
        return floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
    }

    fun normalizeRadii4(radii: FloatArray): FloatArray {
        val out = FloatArray(4)
        for (i in 0 until min(4, radii.size)) {
            val v = radii[i]
            out[i] = if (v.isFinite() && v > 0f) v else 0f
        }
        return out
    }

    /**
     * Critical invariant: never invalidate a tracked owner while `scaleX != 1f`,
     * avoiding per-frame `homeBlur` triggers during workspace zoom/app-open animations.
     */
    fun shouldInvalidateTrackedOwner(previousMatrix: FloatArray, currentMatrix: FloatArray): Boolean {
        if (previousMatrix.size < 9 || currentMatrix.size < 9) return false
        if (abs(currentMatrix[0] - 1f) > OWNER_SCALE_TOLERANCE) return false
        for (i in 0 until 9) {
            if (abs(currentMatrix[i] - previousMatrix[i]) > OWNER_MATRIX_TOLERANCE) {
                return true
            }
        }
        return false
    }

    fun grainAlpha(strength: Float): Int {
        if (!strength.isFinite() || strength <= 0f) return 0
        return (min(1f, strength) * GRAIN_ALPHA_MAX).roundToInt()
    }

    fun generateGrainPixels(size: Int = GRAIN_SIZE, seed: Long = GRAIN_SEED): IntArray {
        val px = IntArray(size * size)
        val rnd = Random(seed)
        for (i in px.indices) {
            val v = rnd.nextInt(256)
            px[i] = if (v < 128) {
                (255 - v * 2) shl 24
            } else {
                (((v - 128) * 2) shl 24) or 0xFFFFFF
            }
        }
        return px
    }
}
