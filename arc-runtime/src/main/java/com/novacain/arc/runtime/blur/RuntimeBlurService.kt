package com.novacain.arc.runtime.blur

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewParent
import android.view.ViewTreeObserver
import com.novacain.arc.bridge.XposedHelpers
import com.novacain.arc.sdk.ArcLogger
import com.novacain.arc.sdk.services.BlurService
import com.novacain.arc.sdk.services.BlurSpec
import com.novacain.arc.sdk.services.LiquidState
import com.novacain.arc.sdk.services.ProcessLiquidState
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shared [BlurService] implementation in `:arc-runtime` (replaces legacy `LucentBlur`).
 *
 * Preserves all critical invariants:
 * 1. Static wallpapers are CPU pre-blurred off the UI thread and cached by radius key.
 * 2. `clear()` resets BOTH `alpha = 0` AND `blurRadius = 0` (transparent blur regions still tax SurfaceFlinger).
 * 3. Patches Android's `BackgroundBlurDrawable.mRectPath` bug with swapped bottom corners.
 * 4. `checkOwners()` does NOT invalidate tracked views while `scaleX != 1f` (avoids per-frame `homeBlur`).
 * 5. Yields whenever [LiquidState.isActive] is true.
 */
class RuntimeBlurService @JvmOverloads constructor(
    private val liquidState: LiquidState = ProcessLiquidState.shared(),
    private val logger: ArcLogger? = null,
) : BlurService {

    internal class BlurEntry(
        val anchor: WeakReference<View>,
        val drawable: Drawable,
    ) {
        var corner: Float = 0f
        var alpha: Int = -1
        var shownCorner: Float = -1f
        var radii: FloatArray? = null
        var off: Boolean = false
    }

    private val entries = ArrayList<BlurEntry>()
    private val roots = WeakHashMap<View, Boolean>()
    private val wallOwners = WeakHashMap<View, FloatArray>()
    private val waitingOwners = WeakHashMap<View, Boolean>()
    private val wallCache = WallpaperBlurCache<Bitmap>(BlurMath.MAX_WALLPAPER_CACHE_ENTRIES)

    private val path = Path()
    private val r4 = FloatArray(4)
    private val wm = Matrix()
    private val inv = Matrix()
    private val tmp9 = FloatArray(9)
    private val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    @Volatile
    private var broken = false
    private var setCorner: Method? = null
    private var setCorner4: Method? = null
    private var setRadius: Method? = null
    private var setColor: Method? = null

    private var grainPaint: Paint? = null
    private var wallShader: BitmapShader? = null
    private var wallShaderBitmap: Bitmap? = null
    private var wallWidth = 0
    private var wallHeight = 0
    private var wallListening = false

    override fun isSystemWindowBlurSupported(): Boolean {
        if (broken) return false
        return runCatching {
            val sysProps = XposedHelpers.findClassIfExists("android.os.SystemProperties", null) ?: return@runCatching true
            val v = XposedHelpers.callStaticMethod(sysProps, "getBoolean", "ro.surface_flinger.supports_background_blur", true)
            v as? Boolean ?: true
        }.getOrDefault(true)
    }

    override fun applyViewBlur(view: View, spec: BlurSpec): Boolean {
        if (liquidState.isActive() || spec.radiusPx <= 0f) {
            clearViewBlur(view)
            return false
        }
        val radius = spec.radiusPx
        view.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
        return true
    }

    override fun clearViewBlur(view: View) {
        view.setRenderEffect(null)
    }

    override fun blurBitmap(source: Bitmap, radiusPx: Float): Bitmap? {
        if (radiusPx <= 0f || source.width <= 0 || source.height <= 0) return null
        val w = source.width
        val h = source.height
        val copy = source.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        val pixels = IntArray(w * h)
        copy.getPixels(pixels, 0, w, 0, 0, w, h)
        val passRadius = max(1, (radiusPx / 2f).roundToInt())
        BlurMath.boxBlur3Pass(pixels, w, h, passRadius)
        copy.setPixels(pixels, 0, w, 0, 0, w, h)
        return copy
    }

    override fun drawSurfaceBlur(
        canvas: Canvas,
        ownerKey: Any,
        anchor: View,
        owner: View,
        region: RectF,
        cornerRadiusPx: Float,
        blurRadiusPx: Int,
        grainStrength: Float,
    ): Boolean {
        if (liquidState.isActive()) {
            clear(ownerKey)
            return false
        }
        if (!canvas.isHardwareAccelerated || region.isEmpty) return false
        r4[0] = cornerRadiusPx
        r4[1] = cornerRadiusPx
        r4[2] = cornerRadiusPx
        r4[3] = cornerRadiusPx
        val drawn = drawStaticWallpaper(canvas, owner, region, r4, blurRadiusPx)
        if (!drawn && !wallCache.isLive) {
            // Static wallpaper is still computing on background thread: do not spawn SurfaceFlinger blur.
            clear(ownerKey)
            return false
        }
        if (drawn) {
            clear(ownerKey)
            if (grainStrength > 0f) {
                path.reset()
                path.addRoundRect(region, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
                val p = getGrainPaint()
                p.alpha = BlurMath.grainAlpha(grainStrength)
                canvas.drawPath(path, p)
            }
            return true
        }
        val entry = getOrCreateEntry(ownerKey, anchor) ?: return false
        setBlurRadiusSafe(entry.drawable, blurRadiusPx)
        entry.corner = cornerRadiusPx
        entry.off = false
        entry.drawable.setBounds(
            region.left.roundToInt(),
            region.top.roundToInt(),
            region.right.roundToInt(),
            region.bottom.roundToInt(),
        )
        updateEntry(entry)
        entry.drawable.draw(canvas)
        if (grainStrength > 0f) {
            path.reset()
            path.addRoundRect(region, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
            val p = getGrainPaint()
            p.alpha = BlurMath.grainAlpha(grainStrength)
            canvas.drawPath(path, p)
        }
        return true
    }

    override fun drawWindowBlurShape(
        canvas: Canvas,
        ownerKey: Any,
        anchor: View,
        region: RectF,
        cornerRadii: FloatArray,
        blurRadiusPx: Int,
    ): Boolean {
        if (liquidState.isActive()) {
            clear(ownerKey)
            return false
        }
        if (!canvas.isHardwareAccelerated || region.isEmpty) return false
        val entry = getOrCreateEntry(ownerKey, anchor) ?: return false
        setBlurRadiusSafe(entry.drawable, max(1, blurRadiusPx))
        val norm = BlurMath.normalizeRadii4(cornerRadii)
        if (entry.radii == null || !entry.radii.contentEquals(norm)) {
            entry.radii = norm
            entry.shownCorner = -1f
        }
        entry.off = false
        entry.drawable.setBounds(
            region.left.roundToInt(),
            region.top.roundToInt(),
            region.right.roundToInt(),
            region.bottom.roundToInt(),
        )
        updateEntry(entry)
        fixRectPath(entry)
        entry.drawable.draw(canvas)
        return true
    }

    override fun clear(ownerKey: Any) {
        val raw = XposedHelpers.getAdditionalInstanceField(ownerKey, FIELD_BLUR_ENTRY) ?: return
        val entry = raw as? BlurEntry ?: return
        if (entry.off) return
        entry.off = true
        entry.alpha = 0
        resetBlurDrawable(entry.drawable) { d, r -> setBlurRadiusSafe(d, r) }
    }

    override fun getWallpaperBlurShader(owner: View, blurRadiusPx: Int): Shader? {
        if (liquidState.isActive() || wallCache.isLive) return null
        val bitmap = requestWallpaperBitmap(owner, blurRadiusPx)
        if (bitmap == null) {
            waitingOwners[owner] = true
            return null
        }
        wm.reset()
        owner.transformMatrixToGlobal(wm)
        if (!wm.invert(inv)) return null
        inv.preScale(wallWidth.toFloat() / bitmap.width, wallHeight.toFloat() / bitmap.height)
        if (wallShader == null || wallShaderBitmap !== bitmap) {
            wallShader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            wallShaderBitmap = bitmap
        }
        wallShader?.setLocalMatrix(inv)
        return wallShader
    }

    override fun drawGrain(canvas: Canvas, strength: Float) {
        val alpha = BlurMath.grainAlpha(strength)
        if (alpha <= 0) return
        val p = getGrainPaint()
        p.alpha = alpha
        canvas.drawPaint(p)
    }

    override fun drawGrainShape(canvas: Canvas, region: RectF, cornerRadii: FloatArray, strength: Float) {
        val alpha = BlurMath.grainAlpha(strength)
        if (alpha <= 0 || region.isEmpty) return
        path.reset()
        path.addRoundRect(region, BlurMath.toPathCornerRadii(cornerRadii, 1f), Path.Direction.CW)
        val p = getGrainPaint()
        p.alpha = alpha
        canvas.drawPath(path, p)
    }

    override fun createGlassBackground(
        view: View,
        cornerRadii: FloatArray,
        tintArgb: Int,
        blurRadiusPx: Int,
        grainStrength: Float,
    ): Drawable? {
        if (liquidState.isActive()) return null
        val entry = getOrCreateEntry(view, view) ?: return null
        val ok = runCatching {
            setRadius?.invoke(entry.drawable, max(1, blurRadiusPx))
            setColor?.invoke(entry.drawable, tintArgb)
            true
        }.getOrDefault(false)
        if (!ok) return null
        entry.radii = BlurMath.normalizeRadii4(cornerRadii)
        entry.shownCorner = -1f
        entry.off = false
        updateEntry(entry)
        return LayerDrawable(arrayOf(entry.drawable, GrainDrawable(entry.radii!!, grainStrength)))
    }

    internal fun resetBlurDrawable(drawable: Drawable, setRadiusFn: (Drawable, Int) -> Unit) {
        drawable.alpha = 0
        setRadiusFn(drawable, 0)
    }

    private fun getOrCreateEntry(key: Any, anchor: View): BlurEntry? {
        if (broken) return null
        val existing = XposedHelpers.getAdditionalInstanceField(key, FIELD_BLUR_ENTRY) as? BlurEntry
        if (existing != null) {
            if (existing !in entries) {
                entries.add(existing)
                watchRoot(anchor.rootView)
            }
            return existing
        }
        return try {
            val root = XposedHelpers.callMethod(anchor, "getViewRootImpl") ?: return null
            val drawable = XposedHelpers.callMethod(root, "createBackgroundBlurDrawable") as? Drawable ?: return null
            if (setCorner == null) {
                val cls = drawable.javaClass
                setCorner = cls.getMethod("setCornerRadius", Float::class.javaPrimitiveType)
                setRadius = cls.getMethod("setBlurRadius", Int::class.javaPrimitiveType)
                setCorner4 = cls.getMethod(
                    "setCornerRadius",
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                )
                setColor = cls.getMethod("setColor", Int::class.javaPrimitiveType)
            }
            val created = BlurEntry(WeakReference(anchor), drawable)
            XposedHelpers.setAdditionalInstanceField(key, FIELD_BLUR_ENTRY, created)
            entries.add(created)
            watchRoot(anchor.rootView)
            created
        } catch (t: Throwable) {
            broken = true
            logger?.w("BackgroundBlurDrawable unavailable, disabling window blur", t)
            null
        }
    }

    private fun setBlurRadiusSafe(drawable: Drawable, radiusPx: Int) {
        runCatching { setRadius?.invoke(drawable, radiusPx) }
    }

    private fun fixRectPath(entry: BlurEntry) {
        val radii = entry.radii ?: return
        runCatching {
            val rectPath = XposedHelpers.getObjectField(entry.drawable, "mRectPath") as? Path ?: return
            if (rectPath.isEmpty) return
            val scale = if (entry.shownCorner > 0f) entry.shownCorner else 1f
            val r8 = BlurMath.toPathCornerRadii(radii, scale)
            val b: Rect = entry.drawable.bounds
            rectPath.reset()
            rectPath.addRoundRect(
                b.left.toFloat(),
                b.top.toFloat(),
                b.right.toFloat(),
                b.bottom.toFloat(),
                r8,
                Path.Direction.CW,
            )
        }
    }

    private fun watchRoot(root: View?) {
        if (root == null || roots.containsKey(root)) return
        roots[root] = true
        root.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                checkOwners()
                for (i in entries.indices.reversed()) {
                    val e = entries[i]
                    val v = e.anchor.get()
                    if (v == null || !v.isAttachedToWindow) {
                        resetBlurDrawable(e.drawable) { d, r -> setBlurRadiusSafe(d, r) }
                        entries.removeAt(i)
                    } else if (!e.off) {
                        updateEntry(e)
                    }
                }
                return true
            }
        })
    }

    private fun updateEntry(entry: BlurEntry) {
        var alphaAcc = 1f
        var scaleAcc = 1f
        var cur: View? = entry.anchor.get()
        while (cur != null) {
            if (cur.visibility != View.VISIBLE) {
                alphaAcc = 0f
                break
            }
            alphaAcc *= cur.alpha
            scaleAcc *= cur.scaleX
            val parent: ViewParent? = cur.parent
            cur = parent as? View
        }
        val alphaInt = (255f * max(0f, min(1f, alphaAcc))).roundToInt()
        if (alphaInt != entry.alpha) {
            entry.alpha = alphaInt
            entry.drawable.alpha = alphaInt
        }
        val radii = entry.radii
        if (radii != null) {
            if (abs(scaleAcc - entry.shownCorner) > 0.005f) {
                entry.shownCorner = scaleAcc
                runCatching {
                    setCorner4?.invoke(
                        entry.drawable,
                        radii[0] * scaleAcc,
                        radii[1] * scaleAcc,
                        radii[2] * scaleAcc,
                        radii[3] * scaleAcc,
                    )
                }
            }
            return
        }
        val corner = entry.corner * scaleAcc
        if (abs(corner - entry.shownCorner) > 0.5f) {
            entry.shownCorner = corner
            runCatching { setCorner?.invoke(entry.drawable, corner) }
        }
    }

    private fun drawStaticWallpaper(
        canvas: Canvas,
        owner: View,
        region: RectF,
        radii: FloatArray,
        blurRadiusPx: Int,
    ): Boolean {
        if (region.isEmpty) return false
        val shader = getWallpaperBlurShader(owner, blurRadiusPx) ?: return false
        wallPaint.shader = shader
        path.reset()
        path.addRoundRect(region, BlurMath.toPathCornerRadii(radii, 1f), Path.Direction.CW)
        canvas.drawPath(path, wallPaint)
        trackOwner(owner)
        return true
    }

    private fun requestWallpaperBitmap(view: View, blurRadiusPx: Int): Bitmap? {
        wallCache.getReady(blurRadiusPx)?.let { return it }
        val gen = wallCache.beginLoad(blurRadiusPx) ?: return wallCache.fallbackBitmap()
        val appCtx = view.context.applicationContext
        val dm = view.resources.displayMetrics
        val sw = dm.widthPixels
        val sh = dm.heightPixels
        listenWallpaper(appCtx)
        Thread({
            var out: Bitmap? = null
            var live = false
            try {
                val wmService = WallpaperManager.getInstance(appCtx)
                live = wmService.wallpaperInfo != null
                if (!live) {
                    val drawable = wmService.drawable
                    if (drawable is BitmapDrawable) {
                        out = renderBlurredWallpaper(drawable.bitmap, sw, sh, blurRadiusPx)
                    }
                }
            } catch (t: Throwable) {
                logger?.w("CPU wallpaper blur failed", t)
            }
            val result = out
            val isLive = live
            Handler(Looper.getMainLooper()).post {
                val applied = wallCache.completeLoad(gen, blurRadiusPx, result, isLive)
                if (applied && result != null) {
                    wallWidth = sw
                    wallHeight = sh
                }
                invalidateOwners()
            }
        }, "arc-wallblur").start()
        return wallCache.fallbackBitmap()
    }

    private fun renderBlurredWallpaper(src: Bitmap?, sw: Int, sh: Int, blurRadiusPx: Int): Bitmap? {
        if (src == null || src.width <= 0 || src.height <= 0 || sw <= 0 || sh <= 0) return null
        val crop = BlurMath.computeNothingWallpaperCrop(src.width, src.height, sw, sh)
        val dims = BlurMath.computeWallpaperBlurDimensions(sw, sh, blurRadiusPx)
        val small = Bitmap.createBitmap(dims.width, dims.height, Bitmap.Config.ARGB_8888)
        Canvas(small).drawBitmap(
            src,
            Rect(crop.left, crop.top, crop.left + crop.width, crop.top + crop.height),
            Rect(0, 0, dims.width, dims.height),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        val pixels = IntArray(dims.width * dims.height)
        small.getPixels(pixels, 0, dims.width, 0, 0, dims.width, dims.height)
        BlurMath.boxBlur3Pass(pixels, dims.width, dims.height, dims.passRadius)
        small.setPixels(pixels, 0, dims.width, 0, 0, dims.width, dims.height)
        return small
    }

    private fun listenWallpaper(ctx: Context) {
        if (wallListening) return
        wallListening = true
        runCatching {
            WallpaperManager.getInstance(ctx).addOnColorsChangedListener(
                { _, which ->
                    if ((which and WallpaperManager.FLAG_SYSTEM) != 0) {
                        wallCache.onWallpaperChanged()
                        invalidateOwners()
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        }.onFailure { logger?.w("Wallpaper listener registration failed", it) }
    }

    private fun trackOwner(owner: View) {
        wm.reset()
        owner.transformMatrixToGlobal(wm)
        var values = wallOwners[owner]
        if (values == null) {
            values = FloatArray(9)
            wallOwners[owner] = values
            watchRoot(owner.rootView)
        }
        wm.getValues(values)
    }

    private fun checkOwners() {
        if (wallOwners.isEmpty()) return
        for ((view, prevMatrix) in wallOwners) {
            if (!view.isAttachedToWindow) continue
            wm.reset()
            view.transformMatrixToGlobal(wm)
            wm.getValues(tmp9)
            if (BlurMath.shouldInvalidateTrackedOwner(prevMatrix, tmp9)) {
                view.invalidate()
            }
        }
    }

    private fun invalidateOwners() {
        for (v in wallOwners.keys) v.invalidate()
        for (v in waitingOwners.keys) v.invalidate()
        waitingOwners.clear()
    }

    private fun getGrainPaint(): Paint {
        grainPaint?.let { return it }
        val n = BlurMath.GRAIN_SIZE
        val px = BlurMath.generateGrainPixels(n, BlurMath.GRAIN_SEED)
        val bmp = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
        grainPaint = paint
        return paint
    }

    private inner class GrainDrawable(
        radiiTlTrBlBr: FloatArray,
        private val strength: Float,
    ) : Drawable() {
        private val r8 = BlurMath.toPathCornerRadii(radiiTlTrBlBr, 1f)
        private val clipPath = Path()

        override fun draw(canvas: Canvas) {
            if (strength <= 0f) return
            clipPath.reset()
            clipPath.addRoundRect(RectF(bounds), r8, Path.Direction.CW)
            val save = canvas.save()
            canvas.clipPath(clipPath)
            drawGrain(canvas, strength)
            canvas.restoreToCount(save)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Suppress("OVERRIDE_DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private companion object {
        const val FIELD_BLUR_ENTRY = "arcBlurEntry"
    }
}
