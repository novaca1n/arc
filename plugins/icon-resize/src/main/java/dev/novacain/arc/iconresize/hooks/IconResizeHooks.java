package dev.novacain.arc.iconresize.hooks;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.BlurService;
import com.novacain.arc.sdk.services.DrawHookBus;
import com.novacain.arc.sdk.services.LiquidState;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.WeakHashMap;

import dev.novacain.arc.iconresize.logic.ResizeGeometry;
import dev.novacain.arc.iconresize.prefs.IconResizeConfig;
import dev.novacain.arc.iconresize.ui.ResizeCornerFrameView;

/**
 * Installs Nothing Launcher hooks for custom-span icons, corner drag frame, and 2x1 folder capsules.
 */
public final class IconResizeHooks {
    private final BlurService blurService;
    private final DrawHookBus drawHookBus;
    private final LiquidState liquidState;
    private final SymbolResolver symbolResolver;
    private final ArcLogger logger;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect savedBounds = new Rect();
    private final WeakHashMap<Drawable, Integer> iconBgCache = new WeakHashMap<>();

    private volatile IconResizeConfig config;
    private IconResizeSymbols symbols;
    private FolderCapsuleHooks folderHooks;
    private int iconSizePx;
    private int drawPadPx;
    private WeakReference<ResizeCornerFrameView> frameRef = new WeakReference<>(null);

    public IconResizeHooks(
            BlurService blurService,
            DrawHookBus drawHookBus,
            LiquidState liquidState,
            SymbolResolver symbolResolver,
            ArcLogger logger,
            IconResizeConfig initialConfig
    ) {
        this.blurService = blurService;
        this.drawHookBus = drawHookBus;
        this.liquidState = liquidState;
        this.symbolResolver = symbolResolver;
        this.logger = logger;
        this.config = initialConfig;
    }

    public void updateConfig(IconResizeConfig updated) {
        this.config = updated;
        if (folderHooks != null) folderHooks.updateConfig(updated);
        if (!updated.enabled) {
            ResizeCornerFrameView frame = frameRef.get();
            if (frame != null) frame.remove();
        }
    }

    public void install(ClassLoader cl) {
        symbols = IconResizeSymbols.resolve(symbolResolver, cl);
        if (!symbols.canHookIcons()) {
            logger.w("icon-resize: missing core Launcher symbols (" + symbolResolver.missingSymbols() + "), skipping", null);
            return;
        }

        if (symbols.reduceShortcut != null) {
            XposedBridge.hookAllMethods(symbols.reduceShortcut, "onClick", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (!config.enabled) return;
                    try {
                        Object sc = p.thisObject;
                        View view = (View) symbols.reduceViewField.get(sc);
                        Object tag = view.getTag();
                        if (!symbols.workspaceItemInfo.isInstance(tag)) return;
                        int sx = symbols.spanXField.getInt(tag);
                        int sy = symbols.spanYField.getInt(tag);
                        int container = symbols.containerField.getInt(tag);
                        if (!ResizeGeometry.isCustomStretchedIcon(sx, sy, container)) return;
                        Activity launcher = (Activity) XposedHelpers.getObjectField(sc, "mTarget");
                        try {
                            XposedHelpers.callMethod(symbols.reducePopupField.get(sc), "hideHighlightIconView");
                        } catch (Throwable ignored) {
                        }
                        if (symbols.reduceCloseMethod != null) {
                            symbols.reduceCloseMethod.invoke(sc, true);
                        }
                        view.post(() -> ResizeApplier.apply(launcher, view, 1, 1, symbols, logger));
                        p.setResult(null);
                    } catch (Throwable t) {
                        logger.w("icon-resize: shrink shortcut failed", t);
                    }
                }
            });
        }

        XposedBridge.hookMethod(symbols.bubbleOnDrawMethod, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!config.enabled) return;
                try {
                    View v = (View) p.thisObject;
                    Object tag = v.getTag();
                    if (!symbols.workspaceItemInfo.isInstance(tag)) return;
                    int sx = symbols.spanXField.getInt(tag);
                    int sy = symbols.spanYField.getInt(tag);
                    int container = symbols.containerField.getInt(tag);
                    if (!ResizeGeometry.isCustomStretchedIcon(sx, sy, container)) return;
                    if (drawStretched(v, (Canvas) p.args[0], sx, sy)) p.setResult(null);
                } catch (Throwable ignored) {
                }
            }
        });

        if (symbols.bubbleGetIconBoundsMethod != null) {
            XposedBridge.hookMethod(symbols.bubbleGetIconBoundsMethod, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (!config.enabled) return;
                    try {
                        View v = (View) p.thisObject;
                        Object tag = v.getTag();
                        if (!symbols.workspaceItemInfo.isInstance(tag)) return;
                        int sx = symbols.spanXField.getInt(tag);
                        int sy = symbols.spanYField.getInt(tag);
                        int container = symbols.containerField.getInt(tag);
                        if (!ResizeGeometry.isCustomStretchedIcon(sx, sy, container)) return;
                        ResizeGeometry.RectBox rb = computeCapsule(v, sx, sy);
                        if (rb == null) return;
                        int ix = Math.round((rb.left + rb.right) / 2f - iconSizePx / 2f);
                        int iy = Math.round((rb.top + rb.bottom) / 2f - iconSizePx / 2f);
                        ((Rect) p.args[1]).set(ix, iy, ix + iconSizePx, iy + iconSizePx);
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        if (symbols.bubbleGetIconSizeMethod != null) {
            XposedBridge.hookMethod(symbols.bubbleGetIconSizeMethod, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (!config.enabled || iconSizePx == 0) return;
                    try {
                        Object tag = ((View) p.thisObject).getTag();
                        if (!symbols.workspaceItemInfo.isInstance(tag)) return;
                        int sx = symbols.spanXField.getInt(tag);
                        int sy = symbols.spanYField.getInt(tag);
                        int container = symbols.containerField.getInt(tag);
                        if (ResizeGeometry.isCustomStretchedIcon(sx, sy, container)) {
                            p.setResult(iconSizePx);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        installCornerFrame();
        folderHooks = new FolderCapsuleHooks(symbols, blurService, drawHookBus, liquidState, logger, config);
        folderHooks.install();
        logger.i("icon-resize: Nothing Launcher hooks installed");
    }

    private void installCornerFrame() {
        if (!symbols.canHookCornerFrame()) {
            logger.w("icon-resize: corner frame symbols unavailable, skipping drag handle", null);
            return;
        }
        XposedBridge.hookAllMethods(symbols.workspace, "beginDragShared", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (!config.enabled) return;
                try {
                    if (p.args.length < 6 || !(p.args[0] instanceof View icon)) return;
                    if (XposedHelpers.getObjectField(p.args[5], "preDragCondition") == null) return;
                    Object tag = icon.getTag();
                    boolean supported = symbols.workspaceItemInfo.isInstance(tag) || symbols.isFolder(tag);
                    if (!supported || symbols.containerField.getInt(tag) != -100) return;
                    Activity launcher = findActivity(icon.getContext());
                    if (launcher == null) return;
                    ensureIconMetrics(launcher);
                    ViewGroup layer = (ViewGroup) XposedHelpers.callMethod(launcher, "getDragLayer");
                    ResizeCornerFrameView old = frameRef.get();
                    if (old != null) old.remove();
                    ResizeCornerFrameView[] holder = new ResizeCornerFrameView[1];
                    holder[0] = new ResizeCornerFrameView(
                            launcher, layer, icon, symbols, logger, iconSizePx, drawPadPx,
                            () -> {
                                if (frameRef.get() == holder[0]) {
                                    frameRef = new WeakReference<>(null);
                                }
                            }
                    );
                    layer.addView(holder[0], new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    frameRef = new WeakReference<>(holder[0]);
                } catch (Throwable t) {
                    logger.w("icon-resize: corner frame attach failed", t);
                }
            }
        });

        if (symbols.popupInterceptMethod != null) {
            XposedBridge.hookMethod(symbols.popupInterceptMethod, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    ResizeCornerFrameView f = frameRef.get();
                    MotionEvent e = (MotionEvent) p.args[0];
                    if (f == null || e.getActionMasked() != MotionEvent.ACTION_DOWN) return;
                    if (!f.menuState.onHandleTouchDown(f.isOnHandle(e.getX(), e.getY()))) return;
                    XposedHelpers.callMethod(p.thisObject, "close", true);
                    p.setResult(false);
                }
            });
        }

        XC_MethodHook closedHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                ResizeCornerFrameView f = frameRef.get();
                if (f != null && f.menuState.shouldRemoveOnPopupClose()) {
                    f.remove();
                }
            }
        };
        XposedBridge.hookAllMethods(symbols.arrowPopup, "closeComplete", closedHook);
        XposedBridge.hookAllMethods(symbols.ntPopupContainer, "closeComplete", closedHook);
    }

    private void ensureIconMetrics(Activity launcher) {
        if (iconSizePx != 0) return;
        Object dp = XposedHelpers.callMethod(launcher, "getDeviceProfile");
        iconSizePx = XposedHelpers.getIntField(dp, "iconSizePx");
        drawPadPx = XposedHelpers.getIntField(dp, "iconDrawablePaddingPx");
    }

    private ResizeGeometry.RectBox computeCapsule(View v, int sx, int sy) {
        if (iconSizePx == 0) {
            Activity a = findActivity(v.getContext());
            if (a == null) return null;
            ensureIconMetrics(a);
        }
        if (!(v instanceof TextView tv)) return null;
        Paint.FontMetrics fm = tv.getPaint().getFontMetrics();
        return ResizeGeometry.computeIconCapsuleRect(
                v.getWidth(), v.getHeight(), sx, sy, iconSizePx, drawPadPx, fm.descent - fm.ascent);
    }

    private boolean drawStretched(View v, Canvas c, int sx, int sy) throws Exception {
        Drawable icon = symbols.getIconMethod != null ? (Drawable) symbols.getIconMethod.invoke(v) : null;
        ResizeGeometry.RectBox rb = computeCapsule(v, sx, sy);
        if (icon == null || rb == null) return false;

        TextView tv = (TextView) v;
        TextPaint tp = tv.getPaint();
        Paint.FontMetrics fm = tp.getFontMetrics();
        float r = Math.min(rb.width(), rb.height()) / 2f;
        fillPaint.setColor(sampleIconBackground(icon));
        c.drawRoundRect(rb.left, rb.top, rb.right, rb.bottom, r, r, fillPaint);

        savedBounds.set(icon.getBounds());
        int ix = Math.round((rb.left + rb.right) / 2f - iconSizePx / 2f);
        int iy = Math.round((rb.top + rb.bottom) / 2f - iconSizePx / 2f);
        icon.setBounds(ix, iy, ix + iconSizePx, iy + iconSizePx);
        icon.draw(c);
        icon.setBounds(savedBounds);

        CharSequence text = tv.getText();
        if (text != null && text.length() > 0) {
            tp.setColor(tv.getCurrentTextColor());
            CharSequence ellipsized = TextUtils.ellipsize(text, tp, v.getWidth() - rb.left, TextUtils.TruncateAt.END);
            float tw = tp.measureText(ellipsized, 0, ellipsized.length());
            c.drawText(ellipsized, 0, ellipsized.length(), (v.getWidth() - tw) / 2f, rb.bottom + drawPadPx - fm.ascent, tp);
        }
        return true;
    }

    private int sampleIconBackground(Drawable icon) {
        Integer cached = iconBgCache.get(icon);
        if (cached != null) return cached;
        int color = 0xFF2A2A2E;
        try {
            Field bg = XposedHelpers.findFieldIfExists(icon.getClass(), "colorBg");
            if (bg != null) {
                color = bg.getInt(icon) | 0xFF000000;
            } else {
                Object info = XposedHelpers.getObjectField(icon, "mBitmapInfo");
                color = XposedHelpers.getIntField(info, "color") | 0xFF000000;
                Bitmap b = (Bitmap) XposedHelpers.getObjectField(info, "icon");
                if (b != null && !b.isRecycled()) {
                    Bitmap sw = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
                    for (float fx : new float[]{0.14f, 0.2f, 0.28f}) {
                        int px = sw.getPixel(Math.round(sw.getWidth() * fx), sw.getHeight() / 2);
                        if (Color.alpha(px) > 220) {
                            color = px | 0xFF000000;
                            break;
                        }
                    }
                    if (sw != b) sw.recycle();
                }
            }
        } catch (Throwable ignored) {
        }
        iconBgCache.put(icon, color);
        return color;
    }

    private static Activity findActivity(Context c) {
        while (c instanceof ContextWrapper cw) {
            if (cw instanceof Activity a) return a;
            c = cw.getBaseContext();
        }
        return null;
    }
}
