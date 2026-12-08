package com.novacain.arc.runtime.blur

/**
 * Radius-keyed cache for CPU pre-blurred static wallpapers with generation invalidation.
 */
class WallpaperBlurCache<T>(
    private val maxEntries: Int = BlurMath.MAX_WALLPAPER_CACHE_ENTRIES,
) {
    private val byRadius = LinkedHashMap<Int, T>()
    private var lastReady: T? = null
    private var generation = 0

    var isLive: Boolean = false
        private set

    var isLoading: Boolean = false
        private set

    @Synchronized
    fun getReady(blurRadiusPx: Int): T? = byRadius[blurRadiusPx]

    @Synchronized
    fun fallbackBitmap(): T? = lastReady

    @Synchronized
    fun beginLoad(blurRadiusPx: Int): Int? {
        if (isLive || byRadius.containsKey(blurRadiusPx) || isLoading) return null
        isLoading = true
        return generation
    }

    @Synchronized
    fun completeLoad(loadGeneration: Int, blurRadiusPx: Int, result: T?, live: Boolean): Boolean {
        isLoading = false
        if (loadGeneration != generation) {
            return false
        }
        isLive = live
        if (result != null) {
            lastReady = result
            if (byRadius.size >= maxEntries && !byRadius.containsKey(blurRadiusPx)) {
                byRadius.clear()
            }
            byRadius[blurRadiusPx] = result
        }
        return true
    }

    @Synchronized
    fun onWallpaperChanged() {
        generation++
        byRadius.clear()
        isLive = false
    }

    @Synchronized
    fun size(): Int = byRadius.size
}
