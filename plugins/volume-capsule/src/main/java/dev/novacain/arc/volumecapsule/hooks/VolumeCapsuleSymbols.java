package dev.novacain.arc.volumecapsule.hooks;

import android.view.ViewPropertyAnimator;

import com.novacain.arc.sdk.services.SymbolCandidate;
import com.novacain.arc.sdk.services.SymbolResolver;
import com.novacain.arc.sdk.services.SymbolTable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

/**
 * Isolates fragile SystemUI / synthetic / hidden symbols for `volume-capsule`.
 */
public final class VolumeCapsuleSymbols {
    private static final String DIALOG_CLASS = "com.android.systemui.volume.VolumeDialogImpl";
    private static final String FRAME_CB_CLASS = "android.graphics.HardwareRenderer$FrameDrawingCallback";
    private static final String VRI_CLASS = "android.view.ViewRootImpl";

    static final SymbolTable VOLUME_DIALOG_IMPL = new SymbolTable(
            "systemui.VolumeDialogImpl",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(DIALOG_CLASS, null, Collections.emptyList()))
    );

    static final SymbolTable INIT_DIALOG_SHOW_LAMBDA = new SymbolTable(
            "systemui.VolumeDialogImpl.lambda$initDialog$4",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(DIALOG_CLASS, "lambda$initDialog$4", Collections.emptyList()))
    );

    static final SymbolTable DIALOG_VIEW_FIELD = new SymbolTable(
            "systemui.VolumeDialogImpl.mDialogView",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(DIALOG_CLASS, "mDialogView", Collections.emptyList()))
    );

    static final SymbolTable VOLUME_KEY_RIGHT_FIELD = new SymbolTable(
            "systemui.VolumeDialogImpl.mIsVolumeKeyOnRight",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(DIALOG_CLASS, "mIsVolumeKeyOnRight", Collections.emptyList()))
    );

    static final SymbolTable DIALOG_ROWS_VIEW_FIELD = new SymbolTable(
            "systemui.VolumeDialogImpl.mDialogRowsView",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(DIALOG_CLASS, "mDialogRowsView", Collections.emptyList()))
    );

    static final SymbolTable SHOWING_FIELD = new SymbolTable(
            "systemui.VolumeDialogImpl.mShowing",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(DIALOG_CLASS, "mShowing", Collections.emptyList()))
    );

    static final SymbolTable CONTROLLER_FIELD = new SymbolTable(
            "systemui.VolumeDialogImpl.mController",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(DIALOG_CLASS, "mController", Collections.emptyList()))
    );

    static final SymbolTable ANIMATOR_VIEW_FIELD = new SymbolTable(
            "android.view.ViewPropertyAnimator.mView",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(ViewPropertyAnimator.class.getName(), "mView", Collections.emptyList()))
    );

    static final SymbolTable FRAME_DRAWING_CALLBACK = new SymbolTable(
            "android.graphics.HardwareRenderer$FrameDrawingCallback",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(FRAME_CB_CLASS, null, Collections.emptyList()))
    );

    static final SymbolTable DISPATCH_BLUR_REGIONS = new SymbolTable(
            "android.view.ViewRootImpl.dispatchBlurRegions",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(VRI_CLASS, "dispatchBlurRegions", List.of("[[F", "long")))
    );

    static final SymbolTable REGISTER_RT_FRAME_CALLBACK = new SymbolTable(
            "android.view.ViewRootImpl.registerRtFrameCallback",
            Collections.emptyMap(),
            List.of(new SymbolCandidate(VRI_CLASS, "registerRtFrameCallback", List.of(FRAME_CB_CLASS)))
    );

    public final Class<?> volumeDialogClass;
    public final Field dialogViewField;
    public final Field volumeKeyOnRightField;
    public final Field dialogRowsViewField;
    public final Field showingField;
    public final Field controllerField;
    public final Field animatorViewField;
    public final Class<?> frameCallbackClass;
    public final Method dispatchBlurRegionsMethod;
    public final Method registerRtFrameCallbackMethod;

    private VolumeCapsuleSymbols(
            Class<?> volumeDialogClass,
            Field dialogViewField,
            Field volumeKeyOnRightField,
            Field dialogRowsViewField,
            Field showingField,
            Field controllerField,
            Field animatorViewField,
            Class<?> frameCallbackClass,
            Method dispatchBlurRegionsMethod,
            Method registerRtFrameCallbackMethod
    ) {
        this.volumeDialogClass = volumeDialogClass;
        this.dialogViewField = dialogViewField;
        this.volumeKeyOnRightField = volumeKeyOnRightField;
        this.dialogRowsViewField = dialogRowsViewField;
        this.showingField = showingField;
        this.controllerField = controllerField;
        this.animatorViewField = animatorViewField;
        this.frameCallbackClass = frameCallbackClass;
        this.dispatchBlurRegionsMethod = dispatchBlurRegionsMethod;
        this.registerRtFrameCallbackMethod = registerRtFrameCallbackMethod;
    }

    public static VolumeCapsuleSymbols resolve(SymbolResolver resolver, ClassLoader sysUiLoader) {
        Class<?> dlg = resolver.resolveClass(VOLUME_DIALOG_IMPL, sysUiLoader, null);
        Field dv = resolver.resolveField(DIALOG_VIEW_FIELD, sysUiLoader, null);
        Field right = resolver.resolveField(VOLUME_KEY_RIGHT_FIELD, sysUiLoader, null);
        Field rows = resolver.resolveField(DIALOG_ROWS_VIEW_FIELD, sysUiLoader, null);
        Field showing = resolver.resolveField(SHOWING_FIELD, sysUiLoader, null);
        Field controller = resolver.resolveField(CONTROLLER_FIELD, sysUiLoader, null);
        Field animView = resolver.resolveField(ANIMATOR_VIEW_FIELD, ViewPropertyAnimator.class.getClassLoader(), null);
        Class<?> frameCb = resolver.resolveClass(FRAME_DRAWING_CALLBACK, sysUiLoader, null);
        Method dispatchBlur = resolver.resolveMethod(DISPATCH_BLUR_REGIONS, sysUiLoader, null);
        Method registerCb = resolver.resolveMethod(REGISTER_RT_FRAME_CALLBACK, sysUiLoader, null);
        return new VolumeCapsuleSymbols(dlg, dv, right, rows, showing, controller, animView, frameCb, dispatchBlur, registerCb);
    }

    public boolean canHookDialog() {
        return volumeDialogClass != null && dialogViewField != null && animatorViewField != null;
    }

    public boolean supportsCrossWindowBlur() {
        return frameCallbackClass != null && dispatchBlurRegionsMethod != null && registerRtFrameCallbackMethod != null;
    }
}
