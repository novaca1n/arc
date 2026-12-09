package dev.novacain.arc.sidekey.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;

import java.util.function.BooleanSupplier;

import dev.novacain.arc.sidekey.logic.ArcGlass;
import dev.novacain.arc.sidekey.logic.ButtonMorph;
import dev.novacain.arc.sidekey.logic.ButtonMorphDrawing;

/**
 * Pure-Canvas views and drawables for the bounded mini player.
 */
public final class SideKeyPlayerDrawables {
    private SideKeyPlayerDrawables() {}

    public static final class MorphHost extends FrameLayout {
        public final ButtonMorph.Frame frame = new ButtonMorph.Frame();
        public int edge;
        public float appearance;
        private int tint;
        private final ArcGlass glass = new ArcGlass();
        private final ButtonMorphDrawing outline = new ButtonMorphDrawing();
        private final View.OnTouchListener outsideHandler;

        public MorphHost(Context c, int surfaceColor, View.OnTouchListener outsideHandler) {
            super(c);
            this.tint = surfaceColor;
            this.outsideHandler = outsideHandler;
            setWillNotDraw(false);
            setClipChildren(false);
        }

        public void setTint(int tint) {
            if (this.tint == tint) return;
            this.tint = tint;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (appearance <= 0.001f) return;
            outline.update(edge, frame);
            glass.draw(c, outline.path, tint, getResources().getDisplayMetrics().density, Math.min(1f, appearance));
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            if (appearance <= 0.001f) return;
            c.save();
            c.clipPath(outline.path);
            super.dispatchDraw(c);
            c.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE && outsideHandler != null) {
                return outsideHandler.onTouch(this, e);
            }
            return false;
        }
    }

    public static final class WaveView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int accent;
        private final float d;
        private final BooleanSupplier isPlaying;
        private final BooleanSupplier isAnimating;

        public WaveView(Context c, int accent, float density, BooleanSupplier isPlaying, BooleanSupplier isAnimating) {
            super(c);
            this.accent = accent;
            this.d = density;
            this.isPlaying = isPlaying;
            this.isAnimating = isAnimating;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas c) {
            paint.setColor(accent);
            paint.setStrokeWidth(3f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            boolean active = isPlaying.getAsBoolean();
            float time = SystemClock.uptimeMillis() / 180f;
            for (int i = 0; i < 4; i++) {
                float h = d * (active ? 5f + 13f * (0.5f + 0.5f * (float) Math.sin(time + i * 1.8)) : 5f);
                float x = d * (4f + i * 6f);
                c.drawLine(x, getHeight() / 2f - h / 2f, x, getHeight() / 2f + h / 2f, paint);
            }
            if (active && isAnimating.getAsBoolean() && isAttachedToWindow()) {
                postInvalidateOnAnimation();
            }
        }
    }

    public static final class GlyphButton extends View {
        private final int action;
        private final float d;
        private final int foreground;
        private final int onAccent;
        private final BooleanSupplier isPlaying;
        private final Runnable onCrash;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        public GlyphButton(
                Context c,
                int action,
                float density,
                int foreground,
                int onAccent,
                BooleanSupplier isPlaying,
                Runnable task,
                Runnable onCrash
        ) {
            super(c);
            this.action = action;
            this.d = density;
            this.foreground = foreground;
            this.onAccent = onAccent;
            this.isPlaying = isPlaying;
            this.onCrash = onCrash;
            setFocusable(true);
            setOnClickListener(v -> {
                try {
                    animate().scaleX(1f).scaleY(1f).setDuration(180L).start();
                    task.run();
                } catch (Throwable t) {
                    onCrash.run();
                }
            });
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName(android.widget.Button.class.getName());
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.35f);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            try {
                if (isEnabled()) {
                    int m = e.getActionMasked();
                    if (m == MotionEvent.ACTION_DOWN) {
                        animate().scaleX(0.9f).scaleY(0.9f).setDuration(90L).start();
                    } else if (m == MotionEvent.ACTION_UP || m == MotionEvent.ACTION_CANCEL) {
                        animate().scaleX(1f).scaleY(1f).setDuration(180L).start();
                    }
                }
                return super.onTouchEvent(e);
            } catch (Throwable t) {
                onCrash.run();
                return false;
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            paint.setColor(action == 0 ? onAccent : foreground);
            paint.setStyle(Paint.Style.FILL);
            float x = getWidth() / 2f;
            float y = getHeight() / 2f;
            float s = 10f * d;
            if (action == 3) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f * d);
                paint.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(x - s / 2f, y - s / 2f, x + s / 2f, y + s / 2f, paint);
                c.drawLine(x - s / 2f, y + s / 2f, x + s / 2f, y - s / 2f, paint);
            } else if (action == 0 && isPlaying.getAsBoolean()) {
                c.drawRoundRect(x - s * 0.6f, y - s, x - s * 0.15f, y + s, s * 0.1f, s * 0.1f, paint);
                c.drawRoundRect(x + s * 0.15f, y - s, x + s * 0.6f, y + s, s * 0.1f, s * 0.1f, paint);
            } else {
                float dir = action < 0 ? -1f : 1f;
                path.reset();
                path.moveTo(x - dir * s * 0.65f, y - s);
                path.lineTo(x + dir * s * 0.85f, y);
                path.lineTo(x - dir * s * 0.65f, y + s);
                path.close();
                c.drawPath(path, paint);
                if (action != 0) {
                    c.drawRect(x + dir * s * 0.85f - d, y - s, x + dir * s * 0.85f + d, y + s, paint);
                }
            }
        }
    }

    public static final class BatteryGlyphDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int accent;
        private final int percent;

        public BatteryGlyphDrawable(int accent, int percent) {
            this.accent = accent;
            this.percent = percent;
        }

        @Override
        public void draw(Canvas c) {
            c.save();
            c.translate(getBounds().left, getBounds().top);
            c.scale(getBounds().width() / 32f, getBounds().height() / 32f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.4f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor((accent & 0xFFFFFF) | 0x45000000);
            c.drawCircle(16f, 16f, 12f, paint);
            paint.setColor(accent);
            if (percent > 0) c.drawArc(4f, 4f, 28f, 28f, -90f, 3.6f * percent, false, paint);
            c.drawLine(18f, 10f, 13f, 16f, paint);
            c.drawLine(13f, 16f, 19f, 16f, paint);
            c.drawLine(19f, 16f, 14f, 22f, paint);
            c.restore();
        }

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(ColorFilter filter) {}

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
