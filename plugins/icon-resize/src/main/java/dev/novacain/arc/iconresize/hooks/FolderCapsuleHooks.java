package dev.novacain.arc.iconresize.hooks;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.BlurService;
import com.novacain.arc.sdk.services.DrawHookBus;
import com.novacain.arc.sdk.services.LiquidState;

import java.lang.ref.WeakReference;

import dev.novacain.arc.iconresize.logic.ResizeGeometry;
import dev.novacain.arc.iconresize.prefs.IconResizeConfig;

/**
 * Handles 2x1 folder capsule layout, icon sizing, and backdrop blur via `:arc-sdk` services
 * (`BlurService`, `DrawHookBus`, `LiquidState`) with zero reflection into other plugins.
 */
final class FolderCapsuleHooks {
    private final IconResizeSymbols symbols;
    private final BlurService blurService;
    private final DrawHookBus drawHookBus;
    private final LiquidState liquidState;
    private final ArcLogger logger;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private volatile IconResizeConfig config;
    private boolean capsuleDrawing;
    private WeakReference<View> lastLaunched = new WeakReference<>(null);
    private AutoCloseable drawHookHandle;

    FolderCapsuleHooks(
            IconResizeSymbols symbols,
            BlurService blurService,
            DrawHookBus drawHookBus,
            LiquidState liquidState,
            ArcLogger logger,
            IconResizeConfig initialConfig
    ) {
        this.symbols = symbols;
        this.blurService = blurService;
        this.drawHookBus = drawHookBus;
        this.liquidState = liquidState;
        this.logger = logger;
        this.config = initialConfig;
    }

    void updateConfig(IconResizeConfig updated) {
        this.config = updated;
    }

    void install() {
        if (!symbols.canHookFolderCapsule()) {
            logger.w("icon-resize: BigFolderIcon symbols unavailable, skipping folder capsule hooks", null);
            return;
        }

        drawHookHandle = drawHookBus.register("dev.novacain.arc.icon-resize", 15, new DrawHookBus.Listener() {
            @Override
            public boolean onBeforeDispatchDraw(ViewGroup viewGroup, Canvas canvas) {
                if (!config.enabled || !symbols.bigFolderIcon.isInstance(viewGroup)) return false;
                if (!isCapsule2x1(viewGroup)) return false;
                try {
                    Object back = XposedHelpers.getObjectField(viewGroup, "background");
                    ResizeGeometry.RectBox rb = ResizeGeometry.computeFolderCapsuleRect(
                            viewGroup.getMeasuredWidth(), viewGroup.getMeasuredHeight());
                    RectF r = new RectF(rb.left, rb.top, rb.right, rb.bottom);
                    int col = (Integer) XposedHelpers.callMethod(back, "getBgColor");

                    IconResizeConfig cfg = config;
                    if (cfg.folderCapsuleBlur && cfg.folderCapsuleBlurRadiusDp > 0
                            && !liquidState.isActive(LiquidState.DEFAULT_SCOPE)) {
                        int radiusPx = Math.round(cfg.folderCapsuleBlurRadiusDp
                                * viewGroup.getResources().getDisplayMetrics().density);
                        blurService.drawSurfaceBlur(
                                canvas, back, viewGroup, viewGroup, r,
                                r.height() / 2f, radiusPx, cfg.folderCapsuleGrain
                        );
                    }
                    col = Color.argb(
                            Math.round(Color.alpha(col) * cfg.folderCapsuleOpacity),
                            Color.red(col), Color.green(col), Color.blue(col)
                    );
                    fillPaint.setColor(col);
                    canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, fillPaint);
                    capsuleDrawing = true;
                } catch (Throwable ignored) {
                }
                return false;
            }

            @Override
            public void onAfterDispatchDraw(ViewGroup viewGroup, Canvas canvas) {
                capsuleDrawing = false;
            }
        });

        XposedBridge.hookAllMethods(symbols.bigFolderIcon, "onMeasure", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                View v = (View) p.thisObject;
                if (!config.enabled || !isCapsule2x1(v)) return;
                ResizeGeometry.RectBox r = ResizeGeometry.computeFolderCapsuleRect(
                        v.getMeasuredWidth(), v.getMeasuredHeight());
                View box = (View) XposedHelpers.callMethod(v, "getBigFolderIconContainer");
                int in = Math.round(r.height() * 0.06f);
                box.measure(
                        View.MeasureSpec.makeMeasureSpec(Math.round(r.width()) - 2 * in, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(Math.round(r.height()) - 2 * in, View.MeasureSpec.EXACTLY)
                );
            }
        });

        XposedBridge.hookAllMethods(symbols.bigFolderIcon, "onLayout", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                View v = (View) p.thisObject;
                if (!config.enabled || !isCapsule2x1(v)) return;
                ResizeGeometry.RectBox r = ResizeGeometry.computeFolderCapsuleRect(
                        v.getMeasuredWidth(), v.getMeasuredHeight());
                View box = (View) XposedHelpers.callMethod(v, "getBigFolderIconContainer");
                int in = Math.round(r.height() * 0.06f);
                box.layout(
                        Math.round(r.left) + in, Math.round(r.top) + in,
                        Math.round(r.right) - in, Math.round(r.bottom) - in
                );
                v.post(() -> {
                    if (!isCapsule2x1(v)) return;
                    View last = lastLaunched.get();
                    ViewGroup g = (ViewGroup) box;
                    previewTo(v, last != null && last.getParent() == g
                            ? last : (g.getChildCount() > 0 ? g.getChildAt(0) : null));
                });
            }
        });

        XposedBridge.hookAllMethods(symbols.previewBackground, "drawBackground", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (capsuleDrawing) p.setResult(null);
            }
        });

        if (symbols.itemClickHandler != null) {
            XposedBridge.hookAllMethods(symbols.itemClickHandler, "onClick", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (!config.enabled) return;
                    if (p.args.length == 1 && p.args[0] instanceof View child
                            && symbols.bigFolderIconContainer.isInstance(child.getParent())) {
                        lastLaunched = new WeakReference<>(child);
                        View folder = (View) child.getParent().getParent();
                        if (isCapsule2x1(folder)) previewTo(folder, child);
                    }
                }
            });
        }

        XposedBridge.hookAllMethods(symbols.bigFolderIconContainer, "getChildScale", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (!config.enabled) return;
                try {
                    ViewGroup box = (ViewGroup) p.thisObject;
                    Object info = XposedHelpers.callMethod(box, "getInfo");
                    int i = (Integer) p.args[0];
                    if (symbols.spanYField.getInt(info) != 1 || symbols.spanXField.getInt(info) != 2
                            || i >= Math.min(4, box.getChildCount())) return;
                    Activity a = findActivity(box.getContext());
                    if (a == null) return;
                    int full = XposedHelpers.getIntField(XposedHelpers.callMethod(a, "getDeviceProfile"), "iconSizePx");
                    View child = box.getChildAt(i);
                    if (full > 0 && child.getWidth() > 0) p.setResult((float) child.getWidth() / full);
                } catch (Throwable ignored) {
                }
            }
        });

        XposedBridge.hookAllMethods(symbols.bigFolderIconContainer, "layoutChild", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!config.enabled) return;
                try {
                    ViewGroup box = (ViewGroup) p.thisObject;
                    Object info = XposedHelpers.callMethod(box, "getInfo");
                    View child = (View) p.args[0];
                    if (symbols.spanYField.getInt(info) != 1 || symbols.spanXField.getInt(info) != 2) {
                        int[] orig = (int[]) XposedHelpers.getAdditionalInstanceField(child, "ntCapsule");
                        if (orig != null) {
                            XposedHelpers.removeAdditionalInstanceField(child, "ntCapsule");
                            child.setPadding(orig[1], orig[2], orig[3], orig[4]);
                            setIconSize(child, orig[0]);
                        }
                        return;
                    }
                    int i = box.indexOfChild(child);
                    ResizeGeometry.FolderChildSlot slot = ResizeGeometry.computeFolderChildLayout(
                            i, box.getChildCount(), box.getWidth(), box.getHeight());
                    if (!slot.visible) {
                        child.layout(0, 0, 0, 0);
                    } else {
                        if (XposedHelpers.getAdditionalInstanceField(child, "ntCapsule") == null) {
                            XposedHelpers.setAdditionalInstanceField(child, "ntCapsule", new int[]{
                                    XposedHelpers.getIntField(child, "mIconSize"),
                                    child.getPaddingLeft(), child.getPaddingTop(),
                                    child.getPaddingRight(), child.getPaddingBottom()
                            });
                            child.setPadding(0, 0, 0, 0);
                        }
                        setIconSize(child, slot.size);
                        child.measure(
                                View.MeasureSpec.makeMeasureSpec(slot.size, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(slot.size, View.MeasureSpec.EXACTLY)
                        );
                        child.layout(slot.left, slot.top, slot.right, slot.bottom);
                    }
                    p.setResult(null);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private boolean isCapsule2x1(View bigFolder) {
        try {
            Object info = bigFolder.getTag();
            return ResizeGeometry.isFolderCapsule2x1(
                    symbols.isFolder(info),
                    symbols.spanXField.getInt(info),
                    symbols.spanYField.getInt(info)
            );
        } catch (Throwable t) {
            return false;
        }
    }

    private static void previewTo(View folder, View child) {
        if (child == null || child.getWidth() <= 0) return;
        try {
            Object back = XposedHelpers.getObjectField(folder, "background");
            View box = (View) child.getParent();
            XposedHelpers.setIntField(back, "basePreviewOffsetX", box.getLeft() + child.getLeft());
            XposedHelpers.setIntField(back, "basePreviewOffsetY", box.getTop() + child.getTop());
            XposedHelpers.setIntField(back, "previewSize", child.getWidth());
        } catch (Throwable ignored) {
        }
    }

    private static void setIconSize(View v, int size) {
        try {
            if (XposedHelpers.getIntField(v, "mIconSize") == size) return;
            XposedHelpers.setIntField(v, "mIconSize", size);
            Object icon = XposedHelpers.callMethod(v, "getIcon");
            if (icon != null) XposedHelpers.callMethod(v, "applyCompoundDrawables", icon);
            v.invalidate();
        } catch (Throwable ignored) {
        }
    }

    private static Activity findActivity(Context c) {
        while (c instanceof ContextWrapper cw) {
            if (cw instanceof Activity a) return a;
            c = cw.getBaseContext();
        }
        return null;
    }
}
