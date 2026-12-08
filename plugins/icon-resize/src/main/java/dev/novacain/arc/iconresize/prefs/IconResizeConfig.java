package dev.novacain.arc.iconresize.prefs;

import com.novacain.arc.sdk.PluginPrefs;

/**
 * Immutable hot-reloadable configuration for `dev.novacain.arc.icon-resize`.
 */
public final class IconResizeConfig {
    public final boolean enabled;
    public final boolean folderCapsuleBlur;
    public final float folderCapsuleOpacity;
    public final int folderCapsuleBlurRadiusDp;
    public final float folderCapsuleGrain;

    public IconResizeConfig(
            boolean enabled,
            boolean folderCapsuleBlur,
            float folderCapsuleOpacity,
            int folderCapsuleBlurRadiusDp,
            float folderCapsuleGrain
    ) {
        this.enabled = enabled;
        this.folderCapsuleBlur = folderCapsuleBlur;
        this.folderCapsuleOpacity = clamp01(folderCapsuleOpacity);
        this.folderCapsuleBlurRadiusDp = Math.max(0, Math.min(60, folderCapsuleBlurRadiusDp));
        this.folderCapsuleGrain = clamp01(folderCapsuleGrain);
    }

    public static IconResizeConfig fromPrefs(PluginPrefs prefs) {
        return new IconResizeConfig(
                prefs.getBoolean("enabled", true),
                prefs.getBoolean("folder_capsule_blur", true),
                prefs.getInt("folder_capsule_opacity", 100) / 100f,
                prefs.getInt("folder_capsule_blur_radius", 24),
                prefs.getInt("folder_capsule_grain", 0) / 100f
        );
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
