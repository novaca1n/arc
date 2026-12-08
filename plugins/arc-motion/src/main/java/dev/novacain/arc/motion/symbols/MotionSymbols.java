package dev.novacain.arc.motion.symbols;

import android.graphics.Matrix;
import android.view.Choreographer;
import android.view.SurfaceControl;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;

import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.SymbolCandidate;
import com.novacain.arc.sdk.services.SymbolResolver;
import com.novacain.arc.sdk.services.SymbolTable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Centralized R8, OEM, and hidden-API symbol tables resolved via {@link SymbolResolver}
 * with pre-cached reflection handles and graceful degradation.
 */
public final class MotionSymbols {
    public static final SymbolTable RECTF_SPRING_ANIM = table("launcher.RectFSpringAnim", "com.android.quickstep.util.RectFSpringAnim");
    public static final SymbolTable RECTF_SPRING_LISTENER = table("launcher.RectFSpringAnim.OnUpdateListener", "com.android.quickstep.util.RectFSpringAnim$OnUpdateListener");
    public static final SymbolTable DEFAULT_SPRING_CONFIG = table("launcher.RectFSpringAnim.DefaultSpringConfig", "com.android.quickstep.util.RectFSpringAnim$DefaultSpringConfig");
    public static final SymbolTable SURFACE_PROPERTIES = table("launcher.SurfaceTransaction.SurfaceProperties", "com.android.quickstep.util.SurfaceTransaction$SurfaceProperties");
    public static final SymbolTable ABS_SWIPE_UP_HANDLER = table("launcher.AbsSwipeUpHandler", "com.android.quickstep.AbsSwipeUpHandler");
    public static final SymbolTable NT_LAUNCHER = table("launcher.NTLauncher", "com.nothing.launcher.NTLauncher");
    public static final SymbolTable LAUNCHER = table("launcher.Launcher", "com.android.launcher3.Launcher");
    public static final SymbolTable BUBBLE_TEXT_VIEW = table("launcher.BubbleTextView", "com.android.launcher3.BubbleTextView");
    public static final SymbolTable NT_QUICKSTEP_TRANSITION_MGR = table("launcher.NTQuickstepTransitionManager", "com.android.quickstep.NTQuickstepTransitionManager");
    public static final SymbolTable QUICKSTEP_TRANSITION_MGR = table("launcher.QuickstepTransitionManager", "com.android.launcher3.QuickstepTransitionManager");
    public static final SymbolTable NT_SWIPE_HANDLER_V2 = table("launcher.NTLauncherSwipeHandlerV2", "com.android.quickstep.NTLauncherSwipeHandlerV2");
    public static final SymbolTable TRANSITION_SMOOTH_HELPER = table("launcher.TransitionSmoothHelper", "com.android.quickstep.utils.TransitionSmoothHelper");
    public static final SymbolTable FLOATING_ICON_VIEW = table("launcher.FloatingIconView", "com.android.launcher3.views.FloatingIconView");
    public static final SymbolTable FLOATING_WIDGET_VIEW = table("launcher.FloatingWidgetView", "com.android.quickstep.views.FloatingWidgetView");
    public static final SymbolTable NOTHING_WIDGET = table("launcher.widget.b", "com.nothing.launcher.widget.b");
    public static final SymbolTable DEPTH_GATE = new SymbolTable(
            "launcher.a6.u.b",
            Collections.emptyMap(),
            List.of(new SymbolCandidate("a6.u", "b", Collections.emptyList()))
    );
    public static final SymbolTable DEPTH_GATE_ALT = new SymbolTable(
            "launcher.a6.u.d",
            Collections.emptyMap(),
            List.of(new SymbolCandidate("a6.u", "d", Collections.emptyList()))
    );

    public static final SymbolTable TRANSITION_ANIMATION = table("systemui.TransitionAnimation", "com.android.internal.policy.TransitionAnimation");
    public static final SymbolTable KEYGUARD_TRANSITION_REPO = table("systemui.KeyguardTransitionRepositoryImpl", "com.android.systemui.keyguard.data.repository.KeyguardTransitionRepositoryImpl");
    public static final SymbolTable SHADE_EXPANSION_MGR = table("systemui.ShadeExpansionStateManager", "com.android.systemui.shade.ShadeExpansionStateManager");
    public static final SymbolTable NT_WIDGET_CONTAINER = table("systemui.NTWidgetContainer", "com.nothing.systemui.widget.NTWidgetContainer");
    public static final SymbolTable NOTIFICATION_PANEL_VIEW = table("systemui.NotificationPanelView", "com.android.systemui.shade.NotificationPanelView");

    public static final SymbolTable CHOREOGRAPHER_FRAME_NANOS = new SymbolTable(
            "framework.Choreographer.getFrameTimeNanos",
            Collections.emptyMap(),
            List.of(new SymbolCandidate("android.view.Choreographer", "getFrameTimeNanos", Collections.emptyList()))
    );
    public static final SymbolTable CHOREOGRAPHER_VSYNC_ID = new SymbolTable(
            "framework.Choreographer.getVsyncId",
            Collections.emptyMap(),
            List.of(new SymbolCandidate("android.view.Choreographer", "getVsyncId", Collections.emptyList()))
    );
    public static final SymbolTable SC_MIRROR_SURFACE = new SymbolTable(
            "framework.SurfaceControl.mirrorSurface",
            Collections.emptyMap(),
            List.of(new SymbolCandidate("android.view.SurfaceControl", "mirrorSurface", List.of("android.view.SurfaceControl")))
    );
    public static final SymbolTable SC_IS_SAME_SURFACE = new SymbolTable(
            "framework.SurfaceControl.isSameSurface",
            Collections.emptyMap(),
            List.of(new SymbolCandidate("android.view.SurfaceControl", "isSameSurface", List.of("android.view.SurfaceControl")))
    );
    public static final SymbolTable SC_GET_LAYER_ID = new SymbolTable(
            "framework.SurfaceControl.getLayerId",
            Collections.emptyMap(),
            List.of(new SymbolCandidate("android.view.SurfaceControl", "getLayerId", Collections.emptyList()))
    );
    public static final SymbolTable SC_BUILDER_CONTAINER = new SymbolTable(
            "framework.SurfaceControl.Builder.setContainerLayer",
            Collections.emptyMap(),
            List.of(new SymbolCandidate("android.view.SurfaceControl$Builder", "setContainerLayer", Collections.emptyList()))
    );
    public static final SymbolTable SC_TX_SET_STRETCH_EFFECT = new SymbolTable(
            "framework.SurfaceControl.Transaction.setStretchEffect",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(
                    "android.view.SurfaceControl$Transaction",
                    "setStretchEffect",
                    List.of("android.view.SurfaceControl",
                            "float", "float", "float", "float", "float",
                            "float", "float", "float", "float", "float")
            ))
    );
    public static final SymbolTable SC_TX_SET_MATRIX_5 = new SymbolTable(
            "framework.SurfaceControl.Transaction.setMatrix5",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(
                    "android.view.SurfaceControl$Transaction",
                    "setMatrix",
                    List.of("android.view.SurfaceControl", "float", "float", "float", "float")
            ))
    );
    public static final SymbolTable SC_TX_SET_MATRIX_ARR = new SymbolTable(
            "framework.SurfaceControl.Transaction.setMatrixArr",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(
                    "android.view.SurfaceControl$Transaction",
                    "setMatrix",
                    List.of("android.view.SurfaceControl", Matrix.class.getName(), "[F")
            ))
    );
    public static final SymbolTable SC_TX_SET_CORNER_RADIUS = new SymbolTable(
            "framework.SurfaceControl.Transaction.setCornerRadius",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(
                    "android.view.SurfaceControl$Transaction",
                    "setCornerRadius",
                    List.of("android.view.SurfaceControl", "float")
            ))
    );
    public static final SymbolTable SC_TX_GET_ID = new SymbolTable(
            "framework.SurfaceControl.Transaction.getId",
            Collections.emptyMap(),
            List.of(new SymbolCandidate("android.view.SurfaceControl$Transaction", "getId", Collections.emptyList()))
    );
    public static final SymbolTable LP_TRUSTED_OVERLAY = new SymbolTable(
            "framework.WindowManager.LayoutParams.PRIVATE_FLAG_TRUSTED_OVERLAY",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(WindowManager.LayoutParams.class.getName(), "PRIVATE_FLAG_TRUSTED_OVERLAY", Collections.emptyList()))
    );
    public static final SymbolTable LP_PRIVATE_FLAGS = new SymbolTable(
            "framework.WindowManager.LayoutParams.privateFlags",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(WindowManager.LayoutParams.class.getName(), "privateFlags", Collections.emptyList()))
    );
    public static final SymbolTable ANIM_SET_ROUNDED = new SymbolTable(
            "framework.Animation.setHasRoundedCorners",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(Animation.class.getName(), "setHasRoundedCorners", List.of("boolean")))
    );
    public static final SymbolTable ANIM_SET_BACKDROP = new SymbolTable(
            "framework.Animation.setShowBackdrop",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(Animation.class.getName(), "setShowBackdrop", List.of("boolean")))
    );
    public static final SymbolTable ANIM_SET_BACKDROP_COLOR = new SymbolTable(
            "framework.Animation.setBackdropColor",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(Animation.class.getName(), "setBackdropColor", List.of("int")))
    );

    private static SymbolTable table(String logicalName, String className) {
        return new SymbolTable(logicalName, Collections.emptyMap(), List.of(new SymbolCandidate(className, null, Collections.emptyList())));
    }

    private final SymbolResolver resolver;
    private final ArcLogger logger;
    private final Method frameTimeNanosMethod;
    private final Method vsyncIdMethod;
    private final Method mirrorSurfaceMethod;
    private final Method isSameSurfaceMethod;
    private final Method getLayerIdMethod;
    private final Method setContainerLayerMethod;
    private final Method setStretchEffectMethod;
    private final MethodHandle setMatrix5Handle;
    private final Method setMatrixArrMethod;
    private final Method setCornerRadiusMethod;
    private final Method txGetIdMethod;
    private final Constructor<?> surfaceRetainCtor;
    private final Field lpPrivateFlagsField;
    private final int trustedOverlayFlag;
    private final Method animRoundedMethod;
    private final Method animBackdropMethod;
    private final Method animBackdropColorMethod;

    public MotionSymbols(SymbolResolver resolver, ArcLogger logger) {
        this.resolver = resolver;
        this.logger = logger;
        ClassLoader fw = MotionSymbols.class.getClassLoader();
        this.frameTimeNanosMethod = resolver.resolveMethod(CHOREOGRAPHER_FRAME_NANOS, fw, null);
        this.vsyncIdMethod = resolver.resolveMethod(CHOREOGRAPHER_VSYNC_ID, fw, null);
        this.mirrorSurfaceMethod = resolver.resolveMethod(SC_MIRROR_SURFACE, fw, null);
        this.isSameSurfaceMethod = resolver.resolveMethod(SC_IS_SAME_SURFACE, fw, null);
        this.getLayerIdMethod = resolver.resolveMethod(SC_GET_LAYER_ID, fw, null);
        this.setContainerLayerMethod = resolver.resolveMethod(SC_BUILDER_CONTAINER, fw, null);
        this.setStretchEffectMethod = resolver.resolveMethod(SC_TX_SET_STRETCH_EFFECT, fw, null);
        this.setMatrix5Handle = unreflectMatrix5(resolver.resolveMethod(SC_TX_SET_MATRIX_5, fw, null));
        this.setMatrixArrMethod = resolver.resolveMethod(SC_TX_SET_MATRIX_ARR, fw, null);
        this.setCornerRadiusMethod = resolver.resolveMethod(SC_TX_SET_CORNER_RADIUS, fw, null);
        this.txGetIdMethod = resolver.resolveMethod(SC_TX_GET_ID, fw, null);
        this.surfaceRetainCtor = resolveSurfaceRetainCtor();
        this.lpPrivateFlagsField = resolver.resolveField(LP_PRIVATE_FLAGS, fw, null);
        this.trustedOverlayFlag = resolveIntConstant(resolver.resolveField(LP_TRUSTED_OVERLAY, fw, null), 0x20000000);
        this.animRoundedMethod = resolver.resolveMethod(ANIM_SET_ROUNDED, fw, null);
        this.animBackdropMethod = resolver.resolveMethod(ANIM_SET_BACKDROP, fw, null);
        this.animBackdropColorMethod = resolver.resolveMethod(ANIM_SET_BACKDROP_COLOR, fw, null);
    }

    private static MethodHandle unreflectMatrix5(Method method) {
        if (method == null) return null;
        try {
            return MethodHandles.lookup().unreflect(method)
                    .asType(MethodType.methodType(void.class, SurfaceControl.Transaction.class,
                            SurfaceControl.class, float.class, float.class, float.class, float.class));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Constructor<?> resolveSurfaceRetainCtor() {
        try {
            Constructor<?> c = SurfaceControl.class.getDeclaredConstructor(SurfaceControl.class, String.class);
            c.setAccessible(true);
            return c;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int resolveIntConstant(Field field, int fallback) {
        if (field == null) return fallback;
        try {
            return field.getInt(null);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public SymbolResolver resolver() {
        return resolver;
    }

    public Class<?> resolveClass(SymbolTable table, ClassLoader loader) {
        return resolver.resolveClass(table, loader, null);
    }

    public Method resolveDepthGate(ClassLoader loader) {
        Method b = resolver.resolveMethod(DEPTH_GATE, loader, null);
        Method d = resolver.resolveMethod(DEPTH_GATE_ALT, loader, null);
        if (b == null || d == null) return null;
        if (b.getReturnType() != boolean.class || d.getReturnType() != boolean.class
                || !Modifier.isStatic(b.getModifiers()) || !Modifier.isStatic(d.getModifiers())) {
            return null;
        }
        return b;
    }

    public long frameNanos() {
        if (frameTimeNanosMethod != null) {
            try {
                return (Long) frameTimeNanosMethod.invoke(Choreographer.getInstance());
            } catch (Throwable ignored) {
            }
        }
        return AnimationUtils.currentAnimationTimeMillis() * 1_000_000L;
    }

    public long vsyncId() {
        if (vsyncIdMethod != null) {
            try {
                return ((Number) vsyncIdMethod.invoke(Choreographer.getInstance())).longValue();
            } catch (Throwable ignored) {
            }
        }
        return -1L;
    }

    public long layerId(SurfaceControl surface) {
        if (surface == null || getLayerIdMethod == null) return -1L;
        try {
            return ((Number) getLayerIdMethod.invoke(surface)).longValue();
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    public long txId(SurfaceControl.Transaction tx) {
        if (tx == null || txGetIdMethod == null) return -1L;
        try {
            return ((Number) txGetIdMethod.invoke(tx)).longValue();
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    public boolean sameSurface(SurfaceControl a, SurfaceControl b) {
        if (a == null || b == null || !b.isValid()) return false;
        if (a == b || a.equals(b)) return true;
        if (isSameSurfaceMethod != null) {
            try {
                return Boolean.TRUE.equals(isSameSurfaceMethod.invoke(a, b));
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public SurfaceControl retainSurface(SurfaceControl source, String name) {
        if (surfaceRetainCtor == null || source == null) return null;
        try {
            return (SurfaceControl) surfaceRetainCtor.newInstance(source, name);
        } catch (Throwable t) {
            if (logger != null) logger.w("arc-motion: retainSurface failed", t);
            return null;
        }
    }

    public SurfaceControl mirrorSurface(SurfaceControl source) {
        if (mirrorSurfaceMethod == null || source == null) return null;
        try {
            return (SurfaceControl) mirrorSurfaceMethod.invoke(null, source);
        } catch (Throwable t) {
            if (logger != null) logger.w("arc-motion: mirrorSurface failed", t);
            return null;
        }
    }

    public void setContainerLayer(SurfaceControl.Builder builder) {
        if (setContainerLayerMethod == null || builder == null) return;
        try {
            setContainerLayerMethod.invoke(builder);
        } catch (Throwable ignored) {
        }
    }

    public MethodHandle setMatrix5Handle() {
        return setMatrix5Handle;
    }

    public Method setStretchEffectMethod() {
        return setStretchEffectMethod;
    }

    public void setTransactionMatrix(SurfaceControl.Transaction tx, SurfaceControl sc, Matrix m, float[] tmp9) {
        if (setMatrixArrMethod == null || tx == null || sc == null) return;
        try {
            setMatrixArrMethod.invoke(tx, sc, m, tmp9);
        } catch (Throwable ignored) {
        }
    }

    public void setTransactionCornerRadius(SurfaceControl.Transaction tx, SurfaceControl sc, float radius) {
        if (setCornerRadiusMethod == null || tx == null || sc == null) return;
        try {
            setCornerRadiusMethod.invoke(tx, sc, radius);
        } catch (Throwable ignored) {
        }
    }

    public void applyTrustedOverlay(WindowManager.LayoutParams params) {
        if (lpPrivateFlagsField == null || params == null) return;
        try {
            lpPrivateFlagsField.setInt(params, lpPrivateFlagsField.getInt(params) | trustedOverlayFlag);
        } catch (Throwable ignored) {
        }
    }

    public void configureShellAnimation(Animation anim, int backdropColor) {
        try {
            if (animRoundedMethod != null) animRoundedMethod.invoke(anim, true);
            if (animBackdropMethod != null) animBackdropMethod.invoke(anim, true);
            if (animBackdropColorMethod != null) animBackdropColorMethod.invoke(anim, backdropColor);
        } catch (Throwable ignored) {
        }
    }

    public static Field findFieldInHierarchy(Class<?> type, String... names) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (String name : names) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) {
                }
            }
        }
        return null;
    }

    public static Field findFieldOfType(Class<?> owner, Class<?> fieldType) {
        for (Class<?> c = owner; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.getType() == fieldType && !Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    return field;
                }
            }
        }
        return null;
    }

    public static Method findZeroArgMethod(Class<?> type, String name) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    public static Method findStretchMethodFallback() {
        try {
            Class<?>[] sig = new Class<?>[11];
            sig[0] = SurfaceControl.class;
            Arrays.fill(sig, 1, sig.length, float.class);
            Method m = SurfaceControl.Transaction.class.getDeclaredMethod("setStretchEffect", sig);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
