package dev.novacain.arc.sidekey.logic;

import android.view.InputEvent;
import android.view.WindowManager;

import com.novacain.arc.sdk.services.SymbolCandidate;
import com.novacain.arc.sdk.services.SymbolResolver;
import com.novacain.arc.sdk.services.SymbolTable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

/**
 * Centralizes all OEM / SystemUI / Launcher / system_server symbol tables for `plugins/sidekey`.
 */
public final class SideKeySymbols {
    private static final String PWM_CLASS = "com.android.server.policy.PhoneWindowManager";
    private static final String INPUT_GLOBAL_CLASS = "android.hardware.input.InputManagerGlobal";
    private static final String LP_CLASS = WindowManager.LayoutParams.class.getName();
    private static final String SWIPE_HANDLER_CLASS = "com.android.quickstep.LauncherSwipeHandlerV2";
    private static final String HOME_FACTORY_CLASS = "com.android.quickstep.LauncherSwipeHandlerV2$LauncherHomeAnimationFactory";
    private static final String BASE_FACTORY_CLASS = "com.android.quickstep.SwipeUpAnimationLogic$HomeAnimationFactory";
    private static final String TRANSITION_MGR_CLASS = "com.android.launcher3.QuickstepTransitionManager";
    private static final String SPRING_RUNNER_CLASS = "com.android.launcher3.QuickstepTransitionManager$SpringAnimRunner";

    public static final SymbolTable PHONE_WINDOW_MANAGER = new SymbolTable(
            "system_server.PhoneWindowManager",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(PWM_CLASS, null, Collections.emptyList()))
    );

    public static final SymbolTable INPUT_MANAGER_GLOBAL = new SymbolTable(
            "android.hardware.input.InputManagerGlobal",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(INPUT_GLOBAL_CLASS, null, Collections.emptyList()))
    );

    public static final SymbolTable INJECT_INPUT_EVENT = new SymbolTable(
            "android.hardware.input.InputManager.injectInputEvent",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(INPUT_GLOBAL_CLASS, "injectInputEvent", List.of(InputEvent.class.getName(), "int")))
    );

    public static final SymbolTable LP_TYPE_STATUS_BAR_SUB_PANEL = new SymbolTable(
            "android.view.WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(LP_CLASS, "TYPE_STATUS_BAR_SUB_PANEL", Collections.emptyList()))
    );

    public static final SymbolTable LP_PRIVATE_FLAG_TRUSTED_OVERLAY = new SymbolTable(
            "android.view.WindowManager.LayoutParams.PRIVATE_FLAG_TRUSTED_OVERLAY",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(LP_CLASS, "PRIVATE_FLAG_TRUSTED_OVERLAY", Collections.emptyList()))
    );

    private static final SymbolTable LP_CAPTURE_EXCLUSION = new SymbolTable(
            "android.view.WindowManager.LayoutParams.PRIVATE_FLAG_IS_ROUNDED_CORNERS_OVERLAY",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(LP_CLASS, "PRIVATE_FLAG_IS_ROUNDED_CORNERS_OVERLAY", Collections.emptyList()))
    );

    public static final SymbolTable LP_PRIVATE_FLAGS_FIELD = new SymbolTable(
            "android.view.WindowManager.LayoutParams.privateFlags",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(LP_CLASS, "privateFlags", Collections.emptyList()))
    );

    public static final SymbolTable LAUNCHER_SWIPE_HANDLER = new SymbolTable(
            "launcher.LauncherSwipeHandlerV2",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(SWIPE_HANDLER_CLASS, null, Collections.emptyList()))
    );

    public static final SymbolTable LAUNCHER_HOME_FACTORY = new SymbolTable(
            "launcher.LauncherHomeAnimationFactory",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(HOME_FACTORY_CLASS, null, Collections.emptyList()))
    );

    public static final SymbolTable BASE_HOME_FACTORY = new SymbolTable(
            "launcher.HomeAnimationFactory",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(BASE_FACTORY_CLASS, null, Collections.emptyList()))
    );

    public static final SymbolTable QUICKSTEP_TRANSITION_MGR = new SymbolTable(
            "launcher.QuickstepTransitionManager",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(TRANSITION_MGR_CLASS, null, Collections.emptyList()))
    );

    public static final SymbolTable SPRING_ANIM_RUNNER = new SymbolTable(
            "launcher.SpringAnimRunner",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(SPRING_RUNNER_CLASS, null, Collections.emptyList()))
    );

    private SideKeySymbols() {}

    public static int resolveStatusBarSubPanelType(SymbolResolver resolver) {
        Field f = resolver.resolveField(LP_TYPE_STATUS_BAR_SUB_PANEL, WindowManager.LayoutParams.class.getClassLoader(), null);
        if (f != null) {
            try {
                return f.getInt(null);
            } catch (Throwable ignored) {
            }
        }
        return 2017;
    }

    public static int resolveTrustedOverlayFlag(SymbolResolver resolver) {
        Field f = resolver.resolveField(LP_PRIVATE_FLAG_TRUSTED_OVERLAY, WindowManager.LayoutParams.class.getClassLoader(), null);
        if (f != null) {
            try {
                return f.getInt(null);
            } catch (Throwable ignored) {
            }
        }
        return 0x20000000;
    }

    /** WindowStateAnimator creates these surfaces with SurfaceControl.SKIP_SCREENSHOT. */
    public static void configureOverlay(SymbolResolver resolver, WindowManager.LayoutParams params) {
        ClassLoader loader = WindowManager.LayoutParams.class.getClassLoader();
        Field field = resolver.resolveField(LP_PRIVATE_FLAGS_FIELD, loader, null);
        Field exclusion = resolver.resolveField(LP_CAPTURE_EXCLUSION, loader, null);
        if (field == null || exclusion == null) {
            throw new IllegalStateException("Capture-excluded overlay unavailable");
        }
        try {
            field.setInt(params, ArcOverlayStyle.captureExcludedFlags(field.getInt(params), resolveTrustedOverlayFlag(resolver), exclusion.getInt(null)));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot configure capture-excluded overlay", e);
        }
    }

    public static Method resolveInjectMethod(Class<?> inputObj) {
        if (inputObj == null) return null;
        try {
            return inputObj.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
