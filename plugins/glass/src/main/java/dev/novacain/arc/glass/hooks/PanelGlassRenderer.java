package dev.novacain.arc.glass.hooks;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;

import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.BlurService;
import com.novacain.arc.sdk.services.DrawHookBus;
import com.novacain.arc.sdk.services.LiquidState;

import dev.novacain.arc.glass.logic.GlassMath;

/**
 * Shared floating-panel glass renderer (`VolumeDialogImpl` and `ArrowPopup`) subscribed to [DrawHookBus].
 */
final class PanelGlassRenderer {
    private static final int GLASS_TAG = 0x7e4e5401;

    private static final class PanelSpec {
        final float alpha;
        final int blurPx;
        final float grain;

        PanelSpec(float alpha, int blurPx, float grain) {
            this.alpha = alpha;
            this.blurPx = blurPx;
            this.grain = grain;
        }
    }

    private final String pluginId;
    private final BlurService blurService;
    private final LiquidState liquidState;
    private final ArcLogger logger;

    PanelGlassRenderer(
            String pluginId,
            BlurService blurService,
            DrawHookBus drawHookBus,
            LiquidState liquidState,
            ArcLogger logger
    ) {
        this.pluginId = pluginId;
        this.blurService = blurService;
        this.liquidState = liquidState;
        this.logger = logger;
        drawHookBus.register(pluginId, 5, new DrawHookBus.Listener() {
            @Override
            public boolean onBeforeDispatchDraw(ViewGroup viewGroup, Canvas canvas) {
                if (viewGroup.getTag(GLASS_TAG) instanceof PanelSpec spec) {
                    try {
                        drawPanel(viewGroup, canvas, spec);
                    } catch (Throwable t) {
                        logger.w(pluginId + ": panel glass draw failed", t);
                        viewGroup.setTag(GLASS_TAG, null);
                    }
                }
                return false;
            }

            @Override
            public void onAfterDispatchDraw(ViewGroup viewGroup, Canvas canvas) {
            }
        });
    }

    void glassify(View root, boolean on, float alpha, float blurDp, float grain) {
        if (root == null) return;
        boolean effective = on && !liquidState.isActive(LiquidState.DEFAULT_SCOPE);
        int blurPx = effective
                ? Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, blurDp, root.getResources().getDisplayMetrics()))
                : 0;
        PanelSpec spec = effective ? new PanelSpec(alpha, blurPx, grain) : null;
        walk(root, spec, 0);
    }

    private void walk(View v, PanelSpec spec, int depth) {
        if (depth > 10 || !(v instanceof ViewGroup g)) return;
        boolean target = spec != null && findFill(v.getBackground(), 0) != null;
        Object prev = v.getTag(GLASS_TAG);
        v.setTag(GLASS_TAG, target ? spec : null);
        if (prev != null && !target) {
            blurService.clear(v);
        }
        if (prev != null || target) {
            v.invalidate();
        }
        for (int i = 0; i < g.getChildCount(); i++) {
            walk(g.getChildAt(i), spec, depth + 1);
        }
    }

    private void drawPanel(View v, Canvas c, PanelSpec spec) {
        if (liquidState.isActive(LiquidState.DEFAULT_SCOPE)) {
            blurService.clear(v);
            return;
        }
        GradientDrawable gd = findFill(v.getBackground(), 0);
        if (gd == null) return;
        Rect b = gd.getBounds();
        Drawable bg = v.getBackground();
        if (b.width() < 2 || b.height() < 2 || gd.getAlpha() == 0 || (bg != null && bg.getAlpha() == 0)) {
            blurService.clear(v);
            return;
        }
        RectF r = new RectF(b);
        r.offset(v.getScrollX(), v.getScrollY());
        float[] rad = extractRadii(gd, b.width(), b.height());
        if (!blurService.drawWindowBlurShape(c, v, v, r, rad, spec.blurPx)) return;

        int save = c.saveLayerAlpha(r, Math.round(255f * spec.alpha));
        c.translate(v.getScrollX(), v.getScrollY());
        if (bg != null) bg.draw(c);
        c.restoreToCount(save);

        blurService.drawGrainShape(c, r, rad, spec.grain);
    }

    private static GradientDrawable findFill(Drawable d, int depth) {
        if (d == null || depth > 4) return null;
        if (d instanceof GradientDrawable gd) return gd;
        if (d instanceof LayerDrawable ld) {
            for (int i = 0; i < ld.getNumberOfLayers(); i++) {
                if (ld.getId(i) == android.R.id.mask) continue;
                GradientDrawable g = findFill(ld.getDrawable(i), depth + 1);
                if (g != null) return g;
            }
            return null;
        }
        if (d instanceof DrawableWrapper dw) {
            return findFill(dw.getDrawable(), depth + 1);
        }
        if (d instanceof DrawableContainer && d.getCurrent() != d) {
            return findFill(d.getCurrent(), depth + 1);
        }
        return null;
    }

    private static float[] extractRadii(GradientDrawable gd, int width, int height) {
        boolean isOval = gd.getShape() == GradientDrawable.OVAL;
        float[] arr = null;
        if (!isOval) {
            try {
                arr = gd.getCornerRadii();
            } catch (Throwable ignored) {
            }
        }
        return GlassMath.computeCornerRadii(isOval, arr, gd.getCornerRadius(), width, height);
    }
}
