package dev.novacain.arc.sidekey.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;

/**
 * Pure-Canvas monochrome surfaces, thin progress bar, and pill buttons for Mini Player & Battery Pill.
 */
public final class SideKeyPlayerDrawables {
    private SideKeyPlayerDrawables() {}

    /**
     * Rounded card host (#0B0B0D or #0A0A0C) with exact 28dp radius and 1dp #1F1F22 hairline border.
     */
    public static final class CardSurfaceHost extends FrameLayout {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clipPath = new Path();
        private final RectF cardRect = new RectF();
        private final float density;
        private final float radiusPx;
        private final View.OnTouchListener outsideHandler;
        private int surfaceColor;

        public CardSurfaceHost(Context c, int initialSurfaceColor, float density, View.OnTouchListener outsideHandler) {
            super(c);
            this.surfaceColor = initialSurfaceColor;
            this.density = density;
            this.radiusPx = 28f * density;
            this.outsideHandler = outsideHandler;
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(initialSurfaceColor);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(Math.max(1f, density));
            borderPaint.setColor(ArcOverlayStyle.CARD_BORDER);
            setWillNotDraw(false);
            setClipChildren(false);
        }

        public void setSurfaceColor(int color) {
            if (this.surfaceColor == color) return;
            this.surfaceColor = color;
            fillPaint.setColor(color);
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            float inset = Math.max(1f, density) * 0.5f;
            cardRect.set(inset, inset, Math.max(inset, w - inset), Math.max(inset, h - inset));
            clipPath.reset();
            clipPath.addRoundRect(cardRect, radiusPx, radiusPx, Path.Direction.CW);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (getWidth() <= 0 || getHeight() <= 0) return;
            c.drawRoundRect(cardRect, radiusPx, radiusPx, fillPaint);
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            if (getWidth() <= 0 || getHeight() <= 0) return;
            c.save();
            c.clipPath(clipPath);
            super.dispatchDraw(c);
            c.restore();
            // Crisp 1dp hairline border drawn cleanly on top
            c.drawRoundRect(cardRect, radiusPx, radiusPx, borderPaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE && outsideHandler != null) {
                return outsideHandler.onTouch(this, e);
            }
            return false;
        }
    }

    /**
     * Clean 2.5–3dp horizontal monochrome progress bar (#FFFFFF fill on #242428 track).
     * Supports interactive scrubbing when {@code interactive} is true.
     */
    public static final class ThinProgressBar extends View {
        public interface ScrubListener {
            void onScrubStart();
            void onScrubProgress(int progress);
            void onScrubStop(int progress);
        }

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();
        private final float density;
        private final boolean interactive;
        private int progress; // 0..1000
        private boolean scrubbing;
        private ScrubListener listener;

        public ThinProgressBar(Context c, float density, boolean interactive) {
            super(c);
            this.density = density;
            this.interactive = interactive;
            paint.setStyle(Paint.Style.FILL);
        }

        public void setScrubListener(ScrubListener listener) {
            this.listener = listener;
        }

        public void setProgress(int value) {
            int clamped = Math.max(0, Math.min(1000, value));
            if (this.progress != clamped) {
                this.progress = clamped;
                invalidate();
            }
        }

        public int getProgress() {
            return progress;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!interactive || !isEnabled()) return false;
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                scrubbing = true;
                updateFromTouch(e.getX());
                if (listener != null) {
                    listener.onScrubStart();
                    listener.onScrubProgress(progress);
                }
                return true;
            } else if (action == MotionEvent.ACTION_MOVE && scrubbing) {
                updateFromTouch(e.getX());
                if (listener != null) listener.onScrubProgress(progress);
                return true;
            } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && scrubbing) {
                updateFromTouch(e.getX());
                scrubbing = false;
                invalidate();
                if (listener != null) listener.onScrubStop(progress);
                return true;
            }
            return false;
        }

        private void updateFromTouch(float x) {
            int w = getWidth();
            if (w <= 0) return;
            float ratio = Math.max(0f, Math.min(1f, x / w));
            progress = Math.round(ratio * 1000f);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float barH = (scrubbing ? 4.0f : 3.0f) * density;
            float cy = h * 0.5f;
            float top = cy - barH * 0.5f;
            float bottom = cy + barH * 0.5f;
            float radius = barH * 0.5f;

            trackRect.set(0f, top, w, bottom);
            paint.setColor(ArcOverlayStyle.TRACK_BG);
            c.drawRoundRect(trackRect, radius, radius, paint);

            float fillW = w * (progress / 1000f);
            if (fillW > 0.5f) {
                fillRect.set(0f, top, Math.max(barH, fillW), bottom);
                paint.setColor(ArcOverlayStyle.TEXT_PRIMARY);
                c.drawRoundRect(fillRect, radius, radius, paint);
            }
            if (scrubbing) {
                float thumbX = Math.max(4f * density, Math.min(w - 4f * density, fillW));
                paint.setColor(ArcOverlayStyle.TEXT_PRIMARY);
                c.drawCircle(thumbX, cy, 4.5f * density, paint);
            }
        }
    }

    /**
     * Wide capsule transport button (Prev / Play-Pause / Next) on translucent rgba(255,255,255,0.09) pill.
     */
    public static final class PillTransportButton extends View {
        private final int action; // -1 prev, 0 play/pause, +1 next
        private final float d;
        private final BooleanSupplier isPlaying;
        private final Runnable onCrash;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        public PillTransportButton(
                Context c,
                int action,
                float density,
                BooleanSupplier isPlaying,
                Runnable task,
                Runnable onCrash
        ) {
            super(c);
            this.action = action;
            this.d = density;
            this.isPlaying = isPlaying;
            this.onCrash = onCrash;
            setFocusable(true);
            setOnClickListener(v -> {
                try {
                    animate().scaleX(1f).scaleY(1f).setDuration(140L).start();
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
            setAlpha(enabled ? 1f : 0.34f);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            try {
                if (isEnabled()) {
                    int m = e.getActionMasked();
                    if (m == MotionEvent.ACTION_DOWN) {
                        animate().scaleX(0.94f).scaleY(0.94f).setDuration(80L).start();
                    } else if (m == MotionEvent.ACTION_UP || m == MotionEvent.ACTION_CANCEL) {
                        animate().scaleX(1f).scaleY(1f).setDuration(150L).start();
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
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;

            // Soft translucent dark-grey pill rgba(255,255,255,0.09), corner radius 17dp
            rect.set(0f, 0f, w, h);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ArcOverlayStyle.BUTTON_FILL);
            c.drawRoundRect(rect, 17f * d, 17f * d, paint);

            // Crisp pure-white icon centered inside pill
            paint.setColor(ArcOverlayStyle.TEXT_PRIMARY);
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float s = 8.5f * d;

            if (action == 0 && isPlaying.getAsBoolean()) {
                rect.set(cx - s * 0.62f, cy - s * 0.92f, cx - s * 0.16f, cy + s * 0.92f);
                c.drawRoundRect(rect, 1.8f * d, 1.8f * d, paint);
                rect.set(cx + s * 0.16f, cy - s * 0.92f, cx + s * 0.62f, cy + s * 0.92f);
                c.drawRoundRect(rect, 1.8f * d, 1.8f * d, paint);
            } else if (action == 0) {
                path.reset();
                path.moveTo(cx - s * 0.50f, cy - s * 0.92f);
                path.lineTo(cx + s * 0.85f, cy);
                path.lineTo(cx - s * 0.50f, cy + s * 0.92f);
                path.close();
                c.drawPath(path, paint);
            } else {
                float dir = action < 0 ? -1f : 1f;
                path.reset();
                path.moveTo(cx - dir * s * 0.72f, cy - s * 0.82f);
                path.lineTo(cx + dir * s * 0.55f, cy);
                path.lineTo(cx - dir * s * 0.72f, cy + s * 0.82f);
                path.close();
                c.drawPath(path, paint);

                float barCenter = cx + dir * s * 0.72f;
                rect.set(barCenter - 1.15f * d, cy - s * 0.80f, barCenter + 1.15f * d, cy + s * 0.80f);
                c.drawRoundRect(rect, 1.0f * d, 1.0f * d, paint);
            }
        }
    }

    /** Minimalist monochrome placeholder icon when no album art is available. */
    public static final class MusicPlaceholderDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        @Override
        public void draw(Canvas c) {
            int w = getBounds().width();
            int h = getBounds().height();
            if (w <= 0 || h <= 0) return;
            c.save();
            c.translate(getBounds().left + w * 0.5f, getBounds().top + h * 0.5f);
            float u = Math.min(w, h) / 24f;
            paint.setColor(0xFF18181B);
            paint.setStyle(Paint.Style.FILL);
            c.drawRect(-w * 0.5f, -h * 0.5f, w * 0.5f, h * 0.5f, paint);

            paint.setColor(0xFF6E6E73);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f * u);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            path.reset();
            path.moveTo(-2.5f * u, 4.5f * u);
            path.lineTo(-2.5f * u, -4.5f * u);
            path.lineTo(4.5f * u, -6.0f * u);
            path.lineTo(4.5f * u, 2.8f * u);
            c.drawPath(path, paint);

            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(-4.2f * u, 4.5f * u, 2.1f * u, paint);
            c.drawCircle(2.8f * u, 2.8f * u, 2.1f * u, paint);
            c.restore();
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Tiny monochrome white charging bolt for the Battery Pill (shown only while charging). */
    public static final class ChargingBoltView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        public ChargingBoltView(Context c) {
            super(c);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ArcOverlayStyle.TEXT_PRIMARY);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;
            float u = Math.min(w, h) / 24f;
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            path.reset();
            path.moveTo(cx + 1.5f * u, cy - 9.5f * u);
            path.lineTo(cx - 6.0f * u, cy + 1.0f * u);
            path.lineTo(cx - 0.5f * u, cy + 1.0f * u);
            path.lineTo(cx - 2.0f * u, cy + 9.5f * u);
            path.lineTo(cx + 6.0f * u, cy - 1.2f * u);
            path.lineTo(cx + 0.5f * u, cy - 1.2f * u);
            path.close();
            c.drawPath(path, paint);
        }
    }
}
