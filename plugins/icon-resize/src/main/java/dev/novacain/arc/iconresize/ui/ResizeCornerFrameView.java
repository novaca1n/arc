package dev.novacain.arc.iconresize.ui;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import dev.novacain.arc.iconresize.hooks.IconResizeSymbols;
import dev.novacain.arc.iconresize.hooks.ResizeApplier;
import dev.novacain.arc.iconresize.logic.FrameSpring;
import dev.novacain.arc.iconresize.logic.ResizeGeometry;

/**
 * Material You corner resize frame overlay attached to Launcher's DragLayer.
 */
@SuppressLint("ViewConstructor")
public final class ResizeCornerFrameView extends View {
    private static final Typeface MEDIUM = Typeface.create(Typeface.DEFAULT, 500, false);

    public final ResizeGeometry.ResizeMenuState menuState = new ResizeGeometry.ResizeMenuState();

    private final Activity launcher;
    private final ViewGroup layer;
    private final View icon;
    private final ViewGroup cellLayout;
    private final IconResizeSymbols symbols;
    private final ArcLogger logger;
    private final Runnable onRemoved;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF cur = new RectF();
    private final RectF drawR = new RectF();
    private final float density;
    private float cellW;
    private float cellH;
    private float gapX;
    private float gapY;
    private int curX;
    private int curY;
    private int sx;
    private int sy;
    private float downX;
    private float downY;

    private final int primary;
    private final int onPrimary;
    private final int container;
    private final int onContainer;
    private final FrameSpring wSpring = FrameSpring.relative();
    private final FrameSpring hSpring = FrameSpring.relative();
    private final FrameSpring showSpring = FrameSpring.relative();
    private final FrameSpring knobSpring = FrameSpring.relative();
    private final FrameSpring pillSpring = FrameSpring.relative();
    private long lastMs;
    private int labelX = -1;
    private int labelY = -1;
    private String label = "";

    public ResizeCornerFrameView(
            Activity launcher,
            ViewGroup layer,
            View icon,
            IconResizeSymbols symbols,
            ArcLogger logger,
            int iconSizePx,
            int drawPadPx,
            Runnable onRemoved
    ) {
        super(launcher);
        this.launcher = launcher;
        this.layer = layer;
        this.icon = icon;
        this.cellLayout = (ViewGroup) icon.getParent().getParent();
        this.symbols = symbols;
        this.logger = logger;
        this.onRemoved = onRemoved;
        this.density = getResources().getDisplayMetrics().density;

        try {
            Object tag = icon.getTag();
            curX = symbols.spanXField.getInt(tag);
            curY = symbols.spanYField.getInt(tag);
        } catch (Throwable t) {
            curX = 1;
            curY = 1;
        }
        sx = curX;
        sy = curY;
        measureTarget(iconSizePx, drawPadPx);

        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        primary = launcher.getColor(night ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600);
        onPrimary = launcher.getColor(night ? android.R.color.system_accent1_800 : android.R.color.system_accent1_0);
        container = launcher.getColor(night ? android.R.color.system_accent1_700 : android.R.color.system_accent1_100);
        onContainer = launcher.getColor(night ? android.R.color.system_accent1_100 : android.R.color.system_accent1_900);

        wSpring.snap(box.width());
        hSpring.snap(box.height());
        showSpring.snap(0f);
        showSpring.target = 1f;
        knobSpring.snap(0f);
        knobSpring.target = 1f;
        pillSpring.snap(0f);
        invalidate();
    }

    private void measureTarget(int iconSizePx, int drawPadPx) {
        try {
            Object lp = icon.getLayoutParams();
            int cx = (Integer) XposedHelpers.callMethod(lp, "getCellX");
            int cy = (Integer) XposedHelpers.callMethod(lp, "getCellY");
            Rect a = new Rect();
            Rect b = new Rect();
            XposedHelpers.callMethod(cellLayout, "cellToRect", cx, cy, 1, 1, a);
            XposedHelpers.callMethod(cellLayout, "cellToRect", cx + 1, cy + 1, 1, 1, b);
            int[] pt = {0, 0};
            float scale = (Float) XposedHelpers.callMethod(layer, "getDescendantCoordRelativeToSelf", icon, pt);
            cellW = (b.left - a.left) * scale;
            cellH = (b.top - a.top) * scale;
            RectF cap = new RectF();
            boolean folder = symbols.isFolder(icon.getTag());
            if ((curX == 1 && curY == 1) || (curX == 2 && curY == 2) || folder) {
                if (ResizeGeometry.isFolderCapsule2x1(folder, curX, curY)) {
                    ResizeGeometry.RectBox rb = ResizeGeometry.computeFolderCapsuleRect(
                            icon.getMeasuredWidth(), icon.getMeasuredHeight());
                    cap.set(rb.left, rb.top, rb.right, rb.bottom);
                } else {
                    Rect ib = new Rect();
                    if (folder) {
                        XposedHelpers.callMethod(icon, "getPreviewBounds", ib);
                    } else {
                        XposedHelpers.callMethod(icon, "getIconBounds",
                                (Integer) XposedHelpers.callMethod(icon, "getIconSize"), ib);
                    }
                    cap.set(ib);
                }
            } else if (icon instanceof TextView tv) {
                Paint.FontMetrics fm = tv.getPaint().getFontMetrics();
                ResizeGeometry.RectBox rb = ResizeGeometry.computeIconCapsuleRect(
                        icon.getWidth(), icon.getHeight(), curX, curY,
                        iconSizePx, drawPadPx, fm.descent - fm.ascent);
                if (rb != null) {
                    cap.set(rb.left, rb.top, rb.right, rb.bottom);
                }
            }
            float originX = pt[0] + cap.left * scale;
            float originY = pt[1] + cap.top * scale;
            cur.set(originX, originY, originX + cap.width() * scale, originY + cap.height() * scale);
            gapX = cellW - (cur.width() - (curX - 1) * cellW);
            gapY = cellH - (cur.height() - (curY - 1) * cellH);
            box.set(cur);
        } catch (Throwable t) {
            logger.w("icon-resize: frame grid measure failed", t);
        }
    }

    private float corner() {
        return ResizeGeometry.computeCornerRadius(
                symbols.isFolder(icon.getTag()), sx, sy, box.width(), box.height());
    }

    private float handleX() {
        return box.right + 6f * density - (corner() + 6f * density) * 0.29f;
    }

    private float handleY() {
        return box.bottom + 6f * density - (corner() + 6f * density) * 0.29f;
    }

    public boolean isOnHandle(float x, float y) {
        float r = 30f * density;
        return Math.abs(x - handleX()) < r && Math.abs(y - handleY()) < r;
    }

    public void remove() {
        if (menuState.removed) return;
        menuState.markRemoved();
        onRemoved.run();
        layer.post(() -> {
            if (getParent() != null) layer.removeView(this);
        });
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX() + getLeft();
        float y = e.getY() + getTop();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                if (!isOnHandle(x, y)) {
                    remove();
                    return false;
                }
                menuState.dragging = true;
                menuState.grabbed = true;
                downX = x;
                downY = y;
                knobSpring.target = 1.3f;
                pillSpring.target = 1f;
                invalidate();
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!menuState.dragging) return false;
                snap(x - downX, y - downY);
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                if (menuState.dragging && (sx != curX || sy != curY)) {
                    performHapticFeedback(HapticFeedbackConstants.CONFIRM);
                    ResizeApplier.apply(launcher, icon, sx, sy, symbols, logger);
                }
                remove();
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                remove();
                return true;
            }
            default -> {
                return menuState.dragging;
            }
        }
    }

    private void snap(float dx, float dy) {
        ResizeGeometry.Span best = ResizeGeometry.snapToNearestSpan(
                symbols.isFolder(icon.getTag()), curX, curY, dx, dy, cellW, cellH);
        if (best.x != sx || best.y != sy) {
            sx = best.x;
            sy = best.y;
            performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK);
            pillSpring.velocity += 6f;
        }
        wSpring.target = sx * cellW - gapX;
        hSpring.target = sy * cellH - gapY;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = lastMs == 0 ? 0.016f : Math.min(0.032f, (now - lastMs) / 1000f);
        lastMs = now;
        boolean moving = wSpring.step(dt, 700f, 0.62f)
                | hSpring.step(dt, 700f, 0.62f)
                | showSpring.step(dt, 500f, 0.7f)
                | knobSpring.step(dt, 900f, 0.5f)
                | pillSpring.step(dt, 800f, 0.55f);
        box.set(cur.left, cur.top, cur.left + wSpring.value, cur.top + hSpring.value);

        c.translate(-getLeft(), -getTop());
        float a = Math.max(0f, Math.min(1f, showSpring.value));
        float grow = 4f * density + 4f * density * a;
        drawR.set(box);
        drawR.inset(-grow, -grow);
        float rad = corner() + grow;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor((primary & 0x00FFFFFF) | (Math.round(0x29 * a) << 24));
        c.drawRoundRect(drawR, rad, rad, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f * density);
        paint.setColor((primary & 0x00FFFFFF) | (Math.round(255 * a) << 24));
        c.drawRoundRect(drawR, rad, rad, paint);

        float hx = handleX();
        float hy = handleY();
        float kr = 13f * density * Math.max(0f, knobSpring.value);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(primary);
        c.drawCircle(hx, hy, kr, paint);
        if (kr > 4f * density) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(onPrimary);
            float k = kr * 0.42f;
            c.drawLine(hx - k, hy - k, hx + k, hy + k, paint);
            c.drawLine(hx + k, hy + k, hx + k * 0.1f, hy + k, paint);
            c.drawLine(hx + k, hy + k, hx + k, hy + k * 0.1f, paint);
            c.drawLine(hx - k, hy - k, hx - k * 0.1f, hy - k, paint);
            c.drawLine(hx - k, hy - k, hx - k, hy - k * 0.1f, paint);
        }

        float ps = Math.max(0f, pillSpring.value);
        if (ps > 0.02f) {
            if (labelX != sx || labelY != sy) {
                labelX = sx;
                labelY = sy;
                label = sx + " × " + sy;
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeWidth(0f);
            paint.setTextSize(14f * density);
            paint.setTypeface(MEDIUM);
            float tw = paint.measureText(label);
            float ph = 32f * density;
            float pw = tw + 28f * density;
            float px = drawR.centerX();
            float py = drawR.top - 12f * density - ph / 2f;
            if (py - ph / 2f < 8f * density) {
                py = drawR.bottom + 12f * density + ph / 2f;
            }
            c.save();
            c.scale(ps, ps, px, py);
            paint.setColor(container);
            c.drawRoundRect(px - pw / 2f, py - ph / 2f, px + pw / 2f, py + ph / 2f, ph / 2f, ph / 2f, paint);
            paint.setColor(onContainer);
            c.drawText(label, px - tw / 2f, py - (paint.descent() + paint.ascent()) / 2f, paint);
            c.restore();
        }
        if (moving) postInvalidateOnAnimation();
        else lastMs = 0;
    }
}
