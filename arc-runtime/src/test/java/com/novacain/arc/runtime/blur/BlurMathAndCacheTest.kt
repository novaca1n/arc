package com.novacain.arc.runtime.blur

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import com.novacain.arc.sdk.services.DefaultLiquidState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlurMathAndCacheTest {
    @Test
    fun computesNothingWallpaperCropWith110PercentZoomAnd5PercentOffset() {
        val crop = BlurMath.computeNothingWallpaperCrop(
            srcWidth = 1080,
            srcHeight = 2400,
            screenWidth = 1080,
            screenHeight = 2400,
        )
        // k = 1.1 -> cw = round(1080 / 1.1) = 982, ch = round(2400 / 1.1) = 2182
        assertEquals(982, crop.width)
        assertEquals(2182, crop.height)
        // x0 = 1080 * 0.05 = 54 -> cx = round(54 / 1.1) = 49
        assertEquals(49, crop.left)
        // y0 = (2400 * 1.1 - 2400) / 2 = 120 -> cy = round(120 / 1.1) = 109
        assertEquals(109, crop.top)
    }

    @Test
    fun boxBlur3PassPreservesUniformColorAndBlursEdgeSymmetrically() {
        val uniform = IntArray(16 * 16) { 0x80336699.toInt() }
        BlurMath.boxBlur3Pass(uniform, 16, 16, passRadius = 2)
        for (px in uniform) {
            assertEquals(0x80336699.toInt(), px)
        }

        val w = 16
        val h = 16
        val edge = IntArray(w * h) { idx -> if (idx % w < w / 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        BlurMath.boxBlur3Pass(edge, w, h, passRadius = 2)
        val leftMid = edge[8 * w + (w / 2 - 1)] and 0xFF
        val rightMid = edge[8 * w + (w / 2)] and 0xFF
        assertTrue(leftMid in 30..140)
        assertTrue(rightMid in 115..225)
        assertTrue(leftMid < rightMid)
    }

    @Test
    fun toPathCornerRadiiFixesSwappedBottomCornersAndAppliesScale() {
        // Input order: (tl=10, tr=20, bl=30, br=40)
        // Path order:  (tl, tl, tr, tr, br, br, bl, bl)
        val r8 = BlurMath.toPathCornerRadii(floatArrayOf(10f, 20f, 30f, 40f), scale = 0.5f)
        assertArrayEquals(
            floatArrayOf(5f, 5f, 10f, 10f, 20f, 20f, 15f, 15f),
            r8,
            0.0001f,
        )
    }

    @Test
    fun checkOwnersNeverInvalidatesWhileScaleXDiffersFromOne() {
        val prev = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        // Translation changed, but scaleX = 0.85 -> MUST NOT invalidate (avoids homeBlur per-frame)
        val scaledMoved = floatArrayOf(0.85f, 0f, 120f, 0f, 0.85f, 200f, 0f, 0f, 1f)
        assertFalse(BlurMath.shouldInvalidateTrackedOwner(prev, scaledMoved))

        // scaleX = 1.0 and translation changed -> MUST invalidate
        val unscaledMoved = floatArrayOf(1f, 0f, 5f, 0f, 1f, 0f, 0f, 0f, 1f)
        assertTrue(BlurMath.shouldInvalidateTrackedOwner(prev, unscaledMoved))

        // scaleX = 1.0 and matrix unchanged within tolerance -> MUST NOT invalidate
        val unchanged = floatArrayOf(1.0005f, 0f, 0.005f, 0f, 1f, 0f, 0f, 0f, 1f)
        assertFalse(BlurMath.shouldInvalidateTrackedOwner(prev, unchanged))
    }

    @Test
    fun wallpaperBlurCacheKeysByRadiusEvictsAtLimitAndHandlesGenerations() {
        val cache = WallpaperBlurCache<String>(maxEntries = 3)
        val g1 = cache.beginLoad(20)!!
        assertTrue(cache.completeLoad(g1, 20, "bmp-20", live = false))
        assertEquals("bmp-20", cache.getReady(20))

        val g2 = cache.beginLoad(40)!!
        assertTrue(cache.completeLoad(g2, 40, "bmp-40", live = false))
        val g3 = cache.beginLoad(60)!!
        assertTrue(cache.completeLoad(g3, 60, "bmp-60", live = false))
        assertEquals(3, cache.size())

        // 4th distinct radius clears old entries to bound memory
        val g4 = cache.beginLoad(80)!!
        assertTrue(cache.completeLoad(g4, 80, "bmp-80", live = false))
        assertEquals(1, cache.size())
        assertEquals("bmp-80", cache.getReady(80))

        // Stale generation load after wallpaper change is ignored
        val g5 = cache.beginLoad(100)!!
        cache.onWallpaperChanged()
        assertFalse(cache.completeLoad(g5, 100, "stale", live = false))
        assertNull(cache.getReady(100))

        // Live wallpaper marks isLive = true and stops background loads
        val g6 = cache.beginLoad(100)!!
        assertTrue(cache.completeLoad(g6, 100, null, live = true))
        assertTrue(cache.isLive)
        assertNull(cache.beginLoad(120))
    }

    @Test
    fun resetBlurDrawableClearsBothAlphaAndRadiusAndYieldsToLiquidState() {
        val liquid = DefaultLiquidState()
        val service = RuntimeBlurService(liquidState = liquid)

        var recordedAlpha = 255
        var recordedRadius = 42
        val fakeDrawable = object : Drawable() {
            override fun draw(canvas: Canvas) {}
            override fun setAlpha(alpha: Int) {
                recordedAlpha = alpha
            }
            override fun setColorFilter(colorFilter: ColorFilter?) {}
            @Suppress("OVERRIDE_DEPRECATION")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
        service.resetBlurDrawable(fakeDrawable) { _, r -> recordedRadius = r }
        assertEquals(0, recordedAlpha)
        assertEquals(0, recordedRadius)

        // When LiquidState is active, blur rendering yields immediately
        liquid.setActive("global", true)
        val view = View(null)
        assertFalse(
            service.drawSurfaceBlur(
                Canvas(),
                "key",
                view,
                view,
                RectF(0f, 0f, 100f, 100f),
                12f,
                28,
                0.5f,
            ),
        )
        assertFalse(
            service.drawWindowBlurShape(
                Canvas(),
                "key",
                view,
                RectF(0f, 0f, 100f, 100f),
                floatArrayOf(12f, 12f, 12f, 12f),
                28,
            ),
        )
        assertNull(service.getWallpaperBlurShader(view, 28))
    }
}
