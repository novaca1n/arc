package com.novacain.arc.sdk.services

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View

data class BlurSpec(
    val radiusPx: Float,
    val cornerRadiusPx: Float = 0f,
    val tintArgb: Int = 0,
    val grainAlpha: Float = 0f,
)

/**
 * Shared blur rendering contract (replaces cross-plugin reflection into LucentBlur).
 * Any 4-element `cornerRadii` array uses `(topLeft, topRight, bottomLeft, bottomRight)` order.
 */
interface BlurService {
    fun isSystemWindowBlurSupported(): Boolean
    fun applyViewBlur(view: View, spec: BlurSpec): Boolean
    fun clearViewBlur(view: View)
    fun blurBitmap(source: Bitmap, radiusPx: Float): Bitmap?

    /**
     * Renders surface blur (CPU pre-blurred static wallpaper or BackgroundBlurDrawable for live wallpaper)
     * plus optional grain into [canvas] inside [region] with uniform [cornerRadiusPx].
     */
    fun drawSurfaceBlur(
        canvas: Canvas,
        ownerKey: Any,
        anchor: View,
        owner: View,
        region: RectF,
        cornerRadiusPx: Float,
        blurRadiusPx: Int,
        grainStrength: Float,
    ): Boolean = false

    /**
     * Renders a window-level BackgroundBlurDrawable hole with per-corner [cornerRadii]
     * `(topLeft, topRight, bottomLeft, bottomRight)`.
     */
    fun drawWindowBlurShape(
        canvas: Canvas,
        ownerKey: Any,
        anchor: View,
        region: RectF,
        cornerRadii: FloatArray,
        blurRadiusPx: Int,
    ): Boolean = false

    /** Clears and resets both alpha and blurRadius for [ownerKey]. */
    fun clear(ownerKey: Any) {}

    /** Returns a static wallpaper blur shader mapped to [owner]'s local coordinates, or null if live/pending. */
    fun getWallpaperBlurShader(owner: View, blurRadiusPx: Int): Shader? = null

    /** Draws tiled grain over the clipped [canvas] with [strength] in `0..1`. */
    fun drawGrain(canvas: Canvas, strength: Float) {}

    /** Draws tiled grain clipped to [region] with [cornerRadii] `(topLeft, topRight, bottomLeft, bottomRight)`. */
    fun drawGrainShape(canvas: Canvas, region: RectF, cornerRadii: FloatArray, strength: Float) {}

    /** Creates a tinted window-blur + grain background drawable for [view]. */
    fun createGlassBackground(
        view: View,
        cornerRadii: FloatArray,
        tintArgb: Int,
        blurRadiusPx: Int,
        grainStrength: Float,
    ): Drawable? = null
}

object NoOpBlurService : BlurService {
    override fun isSystemWindowBlurSupported(): Boolean = false
    override fun applyViewBlur(view: View, spec: BlurSpec): Boolean = false
    override fun clearViewBlur(view: View) {}
    override fun blurBitmap(source: Bitmap, radiusPx: Float): Bitmap? = null
    override fun drawSurfaceBlur(
        canvas: Canvas,
        ownerKey: Any,
        anchor: View,
        owner: View,
        region: RectF,
        cornerRadiusPx: Float,
        blurRadiusPx: Int,
        grainStrength: Float,
    ): Boolean = false
    override fun drawWindowBlurShape(
        canvas: Canvas,
        ownerKey: Any,
        anchor: View,
        region: RectF,
        cornerRadii: FloatArray,
        blurRadiusPx: Int,
    ): Boolean = false
    override fun clear(ownerKey: Any) {}
    override fun getWallpaperBlurShader(owner: View, blurRadiusPx: Int): Shader? = null
    override fun drawGrain(canvas: Canvas, strength: Float) {}
    override fun drawGrainShape(canvas: Canvas, region: RectF, cornerRadii: FloatArray, strength: Float) {}
    override fun createGlassBackground(
        view: View,
        cornerRadii: FloatArray,
        tintArgb: Int,
        blurRadiusPx: Int,
        grainStrength: Float,
    ): Drawable? = null
}
