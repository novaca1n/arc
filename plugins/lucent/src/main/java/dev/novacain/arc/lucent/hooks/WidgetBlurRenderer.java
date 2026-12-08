package dev.novacain.arc.lucent.hooks;

import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;

import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.services.BlurService;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

import dev.novacain.arc.lucent.logic.LucentPolicy;
import dev.novacain.arc.lucent.prefs.LucentConfig;

/**
 * Widget card blur renderer using `:arc-sdk`'s [BlurService].
 * State is attached per host ViewGroup and used strictly on the UI thread.
 */
final class WidgetBlurRenderer {
    private static final String STATE_KEY = "arcLucentWidgetBlur";

    private final ArrayList<View> cards = new ArrayList<>();
    private final ArrayList<WeakReference<View>> previous = new ArrayList<>();
    private final Outline outline = new Outline();
    private final Rect bounds = new Rect();
    private final RectF region = new RectF();

    static void draw(ViewGroup host, Canvas canvas, boolean enabled, LucentConfig config, BlurService blurService) {
        WidgetBlurRenderer state = (WidgetBlurRenderer) XposedHelpers.getAdditionalInstanceField(host, STATE_KEY);
        if (state == null) {
            if (!enabled) return;
            state = new WidgetBlurRenderer();
            XposedHelpers.setAdditionalInstanceField(host, STATE_KEY, state);
        }
        state.drawCards(host, canvas, enabled, config, blurService);
    }

    private void drawCards(ViewGroup host, Canvas canvas, boolean enabled, LucentConfig config, BlurService blurService) {
        try {
            if (enabled) {
                collect(host, host.getWidth() * host.getHeight(), 0);
            }
            for (int i = 0; i < previous.size();) {
                View view = previous.get(i).get();
                if (view == null || !cards.contains(view)) {
                    if (view != null) blurService.clear(view);
                    previous.remove(i);
                } else {
                    i++;
                }
            }
            for (int i = 0; i < cards.size(); i++) {
                View view = cards.get(i);
                if (!isTracked(view)) previous.add(new WeakReference<>(view));
                Drawable bg = view.getBackground();
                if (bg == null) continue;
                outline.setEmpty();
                bg.getOutline(outline);
                if (!outline.getRect(bounds)) continue;
                float x = bounds.left;
                float y = bounds.top;
                View current = view;
                while (current != host && current != null) {
                    View parent = (View) current.getParent();
                    x += current.getLeft() + current.getTranslationX() - (parent == host ? 0 : parent.getScrollX());
                    y += current.getTop() + current.getTranslationY() - (parent == host ? 0 : parent.getScrollY());
                    current = parent;
                }
                region.set(x, y, x + bounds.width(), y + bounds.height());
                int radiusPx = LucentPolicy.computeBlurRadiusPx(
                        config.blurRadiusDp,
                        view.getResources().getDisplayMetrics().density
                );
                blurService.drawSurfaceBlur(
                        canvas,
                        view,
                        view,
                        host,
                        region,
                        outline.getRadius(),
                        radiusPx,
                        config.grain
                );
            }
        } finally {
            // Do not retain removed RemoteViews strongly between frames.
            cards.clear();
        }
    }

    private boolean isTracked(View view) {
        for (int i = 0; i < previous.size(); i++) {
            if (previous.get(i).get() == view) return true;
        }
        return false;
    }

    private void collect(ViewGroup group, int hostArea, int depth) {
        if (depth > 3 || hostArea <= 0) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            Drawable background = child.getBackground();
            if (background != null
                    && LucentPolicy.isWidgetCardCandidate(child.getWidth(), child.getHeight(), hostArea, depth)
                    && isRoundShape(background)) {
                cards.add(child);
                continue;
            }
            if (child instanceof ViewGroup) {
                collect((ViewGroup) child, hostArea, depth + 1);
            }
        }
    }

    private boolean isRoundShape(Drawable drawable) {
        Drawable current = drawable;
        for (int i = 0; i < 4 && current != null; i++) {
            if (current instanceof GradientDrawable
                    || current instanceof ColorDrawable
                    || current instanceof ShapeDrawable) {
                break;
            }
            if (current instanceof LayerDrawable ld && ld.getNumberOfLayers() > 0) {
                current = ld.getDrawable(0);
            } else if (current instanceof DrawableWrapper dw) {
                current = dw.getDrawable();
            } else if (current instanceof DrawableContainer) {
                Drawable next = current.getCurrent();
                current = next == current ? null : next;
            } else {
                return false;
            }
        }
        if (current == null) return false;
        outline.setEmpty();
        drawable.getOutline(outline);
        return outline.getRect(bounds);
    }
}
