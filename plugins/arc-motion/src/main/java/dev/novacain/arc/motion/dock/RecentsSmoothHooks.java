package dev.novacain.arc.motion.dock;

import android.app.TaskInfo;
import android.graphics.Matrix;
import android.os.Handler;
import android.view.SurfaceControl;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import java.util.List;

import dev.novacain.arc.motion.mirror.ArcLiveMirror;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Hooks {@code TransitionSmoothHelper} for Recents handoff continuity.
 */
final class RecentsSmoothHooks {
    private record StartContext(
            DockProbeSession session,
            SurfaceControl surface,
            SurfaceControl.Transaction tx,
            ArcLiveMirror projection,
            DockProbeSession.RecentsFrame frame
    ) {}

    private final DockProbeCoordinator coordinator;
    private final MotionSymbols symbols;
    private final ArcLogger logger;
    private final Handler mainHandler;
    private final ThreadLocal<DockProbeSession.RecentsFrame> finishFrame = new ThreadLocal<>();
    private final ThreadLocal<StartContext> startContext = new ThreadLocal<>();

    RecentsSmoothHooks(
            DockProbeCoordinator coordinator,
            MotionSymbols symbols,
            ArcLogger logger,
            Handler mainHandler
    ) {
        this.coordinator = coordinator;
        this.symbols = symbols;
        this.logger = logger;
        this.mainHandler = mainHandler;
    }

    void install(ClassLoader loader) {
        Class<?> helper = symbols.resolveClass(MotionSymbols.TRANSITION_SMOOTH_HELPER, loader);
        if (helper == null) return;
        XposedBridge.hookAllMethods(helper, "buildFinishTransaction", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                finishFrame.remove();
                DockProbeSession probe = coordinator.currentSession();
                DockProbeSession.RecentsFrame frame = probe != null ? probe.recentFrame() : null;
                if (frame == null || p.args.length != 2 || p.args[0] == null
                        || !(p.args[1] instanceof SurfaceControl.Transaction)) return;
                try {
                    if (!(XposedHelpers.callMethod(p.args[0], "getChanges") instanceof List<?> changes)) return;
                    for (Object change : changes) {
                        if (XposedHelpers.callMethod(change, "getTaskInfo") instanceof TaskInfo task
                                && task.taskId == frame.taskId()
                                && frame.sourcePackage().equals(DockTargetTracker.probeTaskPackage(task))) {
                            seedRecents(helper, frame);
                            finishFrame.set(frame);
                            return;
                        }
                    }
                } catch (Throwable failure) {
                    if (logger != null) logger.w("arc-motion: seed outgoing recents failed", failure);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                DockProbeSession.RecentsFrame frame = finishFrame.get();
                finishFrame.remove();
                if (!p.hasThrowable() && frame != null && p.args[1] instanceof SurfaceControl.Transaction tx) {
                    try {
                        frame.projection().park(tx);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        });
        XposedBridge.hookAllMethods(helper, "buildStartTransaction", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                startContext.remove();
                DockProbeSession probe = coordinator.currentSession();
                if (probe == null || !probe.testLiveMirror || p.args.length != 4) return;
                int txIdx = p.args[0] instanceof SurfaceControl.Transaction ? 0 : 1;
                if (!(p.args[txIdx] instanceof SurfaceControl.Transaction tx)
                        || !(p.args[txIdx + 1] instanceof Object[] targets)) return;
                try {
                    Object target = DockTargetTracker.probeTarget(targets, 1, probe.sourcePackage);
                    if (target == null || XposedHelpers.getIntField(target, "taskId") != probe.taskId) return;
                    SurfaceControl grid = DockTargetTracker.leash(target);
                    if (grid == null || !grid.isValid() || coordinator.currentSession() != probe) return;
                    DockProbeSession.RecentsFrame frame = probe.recentFrame();
                    if (frame != null) seedRecents(helper, frame);
                    startContext.set(new StartContext(probe, grid, tx, probe.mirrorController().mirror(), frame));
                } catch (Throwable failure) {
                    if (logger != null) logger.w("arc-motion: seed recents start failed", failure);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                StartContext ctx = startContext.get();
                startContext.remove();
                if (p.hasThrowable() || ctx == null || coordinator.currentSession() != ctx.session()
                        || !ctx.surface().isValid()) return;
                try {
                    if (ctx.projection() != null) ctx.projection().park(ctx.tx());
                    if (ctx.frame() != null) {
                        symbols.setTransactionMatrix(ctx.tx(), ctx.surface(), toMatrix(ctx.frame()), new float[9]);
                        ctx.tx().setCrop(ctx.surface(), ctx.frame().crop());
                        symbols.setTransactionCornerRadius(ctx.tx(), ctx.surface(), ctx.frame().radius());
                    }
                    DockProbeSession probe = ctx.session();
                    SurfaceControl grid = ctx.surface();
                    mainHandler.post(() -> {
                        if (coordinator.currentSession() == probe && !probe.ending && !probe.closeBound) {
                            probe.mirrorController().warmCloseMirror(grid);
                        }
                    });
                } catch (Throwable failure) {
                    if (logger != null) logger.w("arc-motion: stage recents leash failed", failure);
                }
            }
        });
    }

    private static void seedRecents(Class<?> helper, DockProbeSession.RecentsFrame frame) {
        XposedHelpers.callStaticMethod(helper, "putData", frame.taskId(), toMatrix(frame),
                frame.crop(), frame.radius() * frame.scale(), frame.scale());
    }

    private static Matrix toMatrix(DockProbeSession.RecentsFrame frame) {
        Matrix matrix = new Matrix();
        matrix.setValues(frame.matrix());
        return matrix;
    }
}
