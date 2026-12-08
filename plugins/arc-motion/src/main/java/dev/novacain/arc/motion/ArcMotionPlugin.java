package dev.novacain.arc.motion;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

import dev.novacain.arc.motion.dock.ArcFloatingPerspective;
import dev.novacain.arc.motion.dock.DockProbeCoordinator;
import dev.novacain.arc.motion.hooks.LauncherAnimHooks;
import dev.novacain.arc.motion.hooks.ShellAnimHooks;
import dev.novacain.arc.motion.pipeline.MotionFramePipeline;
import dev.novacain.arc.motion.prefs.MotionConfig;
import dev.novacain.arc.motion.surfaces.ColorShadeController;
import dev.novacain.arc.motion.surfaces.MotionSurfaces;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Entry point for `dev.novacain.arc.motion` across `com.nothing.launcher` and `com.android.systemui`.
 */
public final class ArcMotionPlugin implements ArcPlugin {
    private static final String LAUNCHER = "com.nothing.launcher";
    private static final String SYSTEMUI = "com.android.systemui";

    private String hostPackage;
    private MotionFramePipeline pipeline;
    private ShellAnimHooks shellHooks;

    @Override
    public void install(ArcContext context) {
        this.hostPackage = context.getHostPackage();
        MotionConfig cfg = loadEffectiveConfig(context.getPrefs());
        MotionSymbols symbols = new MotionSymbols(
                context.getServices().getSymbolResolver(),
                context.getLogger()
        );

        if (LAUNCHER.equals(hostPackage)) {
            this.pipeline = new MotionFramePipeline(cfg);
            DockProbeCoordinator dock = new DockProbeCoordinator(
                    pipeline,
                    symbols,
                    context.getServices().getTransitionCoordinator(),
                    context.getLogger()
            );
            pipeline.attachDockSink(dock);
            dock.install(context.getHostClassLoader());
            new ArcFloatingPerspective(pipeline, symbols, context.getLogger())
                    .install(context.getHostClassLoader());
            new LauncherAnimHooks(context.getHostContext(), pipeline, symbols, context.getLogger())
                    .install(context.getHostClassLoader());
            new MotionSurfaces(
                    pipeline,
                    symbols,
                    context.getServices().getBlurService(),
                    context.getServices().getLiquidState(),
                    context.getLogger()
            ).installLauncher(context.getHostClassLoader());
        } else if (SYSTEMUI.equals(hostPackage)) {
            if (!SYSTEMUI.equals(context.getHostProcess())) {
                return;
            }
            ColorShadeController shade = new ColorShadeController(cfg);
            this.shellHooks = new ShellAnimHooks(cfg, symbols, shade, context.getLogger());
            this.shellHooks.install(context.getHostClassLoader());
        }
    }

    @Override
    public void onPrefsChanged(String key, PluginPrefs prefs) {
        MotionConfig updated = loadEffectiveConfig(prefs);
        if (pipeline != null) {
            pipeline.updateConfig(updated);
        }
        if (shellHooks != null) {
            shellHooks.updateConfig(updated);
        }
    }

    private MotionConfig loadEffectiveConfig(PluginPrefs prefs) {
        MotionConfig cfg = MotionConfig.fromPrefs(prefs);
        return LAUNCHER.equals(hostPackage)
                ? MotionConfig.effectiveForLauncher(cfg, cfg.arcRecovery)
                : cfg;
    }
}
