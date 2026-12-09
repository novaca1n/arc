package dev.novacain.arc.sidekey.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewConfiguration;

import dev.novacain.arc.sidekey.logic.ArcGlass;
import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;
import dev.novacain.arc.sidekey.logic.ButtonMorph;
import dev.novacain.arc.sidekey.logic.StickyMotion;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

public final class SideKeyPulseView extends View implements Runnable {
    private static final long HOLD_WATCHDOG_MS = 3000L;

    private static final class Pulse {
        final StickyMotion edge = new StickyMotion();
        final StickyMotion label = new StickyMotion();
        final StickyMotion iconMix = new StickyMotion();
        long started;
        long expires;
        long messageUntil;
        String text = "";
        String icon = "stock";
        String prior = "stock";
    }

    private final Pulse[] pulses = {new Pulse(), new Pulse(), new Pulse(), new Pulse()};
    private final ArcGlass glass = new ArcGlass();
    private final Path edge = new Path();
    private final Path fill = new Path();
    private final Path progress = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SideKeyGlyph glyph = new SideKeyGlyph();
    private final Runnable onIdle;
    private final float density;
    private final int accent;
    private long lastFrame;
    SideKeyConfig prefs = new SideKeyConfig();

    public SideKeyPulseView(Context context, Runnable onIdle) {
        super(context);
        this.onIdle = onIdle;
        density = getResources().getDisplayMetrics().density;
        accent = context.getColor(android.R.color.system_accent1_200);
        text.setColor(0xFFF7F5FF);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        text.setTextSize(13f * getResources().getDisplayMetrics().scaledDensity);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void showMessage(int kind, String message, String icon) {
        Pulse pulse = pulses[kind];
        long now = SystemClock.uptimeMillis();
        pulse.text = message;
        pulse.prior = pulse.icon;
        pulse.icon = icon == null ? "stock" : icon;
        pulse.iconMix.snap(0f);
        pulse.iconMix.target = 1f;
        pulse.started = 0L;
        pulse.messageUntil = now + ("camera".equals(icon) ? 700L : 1450L);
        pulse.expires = pulse.messageUntil;
        pulse.label.target = 1f;
        pulse.edge.target = 1f;
        schedule();
    }

    public void preview(int kind) {
        Pulse pulse = pulses[kind];
        pulse.started = 0L;
        pulse.expires = SystemClock.uptimeMillis() + 850L;
        pulse.label.target = 0f;
        pulse.messageUntil = 0;
        pulse.edge.target = 1f;
        schedule();
    }

    public void press(int kind, boolean down) {
        Pulse pulse = pulses[kind];
        long now = SystemClock.uptimeMillis();
        pulse.started = down ? now : 0L;
        pulse.expires = Math.max(pulse.messageUntil, now + (down ? HOLD_WATCHDOG_MS : 135L));
        pulse.edge.target = 1f;
        schedule();
    }

    private void schedule() {
        removeCallbacks(this);
        if (lastFrame == 0L) lastFrame = SystemClock.uptimeMillis();
        postOnAnimation(this);
    }

    public void resetAll() {
        removeCallbacks(this);
        lastFrame = 0L;
        for (Pulse pulse : pulses) {
            pulse.edge.snap(0f);
            pulse.label.snap(0f);
            pulse.iconMix.snap(1f);
            pulse.started = pulse.expires = pulse.messageUntil = 0;
            pulse.text = "";
            pulse.icon = pulse.prior = "stock";
        }
    }

    @Override protected void onDetachedFromWindow() {
        resetAll();
        super.onDetachedFromWindow();
    }

    @Override public void run() {
        if (!isAttachedToWindow()) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.max(.001f, Math.min(.032f, (now - lastFrame) / 1000f));
        lastFrame = now;
        float elastic = prefs.elasticity;
        boolean active = false;
        for (Pulse pulse : pulses) {
            if (now >= pulse.expires) {
                pulse.edge.target = 0f;
                pulse.started = 0L;
            }
            if (now >= pulse.messageUntil) pulse.label.target = 0f;
            active |= pulse.edge.stepPanel(dt, elastic) | pulse.label.stepPanel(dt, elastic)
                    | pulse.iconMix.stepPanel(dt, elastic) | pulse.edge.target != 0f;
        }
        invalidate();
        if (active) postOnAnimation(this);
        else onIdle.run();
    }

    @Override protected void onDraw(Canvas canvas) {
        int rotation = getDisplay() == null ? 0 : getDisplay().getRotation();
        long now = SystemClock.uptimeMillis();
        for (int kind = 0; kind < pulses.length; kind++) {
            Pulse pulse = pulses[kind];
            if (pulse.edge.value <= .002f && pulse.label.value <= .002f) continue;
            ButtonMorph.Anchor anchor = ButtonMorph.anchor(prefs.right[kind], prefs.y[kind], rotation, getWidth(), getHeight());
            float hold = pulse.started == 0 ? 0f : Math.min(1f,
                    (now - pulse.started) / (float) ViewConfiguration.getLongPressTimeout());
            int tint = tint(pulse.icon, pulse.label.value);
            canvas.save();
            canvas.translate(anchor.x, anchor.y);
            canvas.rotate(anchor.edge * 90f);
            drawEdge(canvas, pulse.edge.value, hold, tint);
            canvas.restore();
            drawLabel(canvas, anchor, pulse, tint);
        }
    }

    private int tint(String icon, float reveal) {
        if (reveal <= .01f) return accent;
        return switch (icon) {
            case "torch_on" -> 0xFFFFCF85;
            case "torch_off" -> 0xFFAEA5A2;
            default -> accent;
        };
    }

    private void drawEdge(Canvas canvas, float reveal, float hold, int tint) {
        float half = 36f * density * prefs.edgeSize;
        float depth = ArcOverlayStyle.depth(prefs.edgeSize * density, reveal, hold);
        float[] coordinates = ArcOverlayStyle.edgeCurve(depth, half);
        edge.reset();
        edge.moveTo(0f, -half);
        for (int i = 0; i < coordinates.length; i += 6) {
            edge.cubicTo(coordinates[i], coordinates[i + 1], coordinates[i + 2], coordinates[i + 3],
                    coordinates[i + 4], coordinates[i + 5]);
        }
        fill.set(edge);
        fill.close();
        glass.draw(canvas, fill, tint, density, reveal * prefs.edgeIntensity);
        if (hold > 0f) {
            measure.setPath(edge, false);
            progress.reset();
            measure.getSegment(0f, measure.getLength() * hold, progress, true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.7f * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(tint);
            canvas.drawPath(progress, paint);
        }
    }

    private void drawLabel(Canvas canvas, ButtonMorph.Anchor anchor, Pulse pulse, int tint) {
        float opacity = ButtonMorph.unit(pulse.label.value);
        if (opacity < .005f || pulse.text.isEmpty()) return;
        String label = TextUtils.ellipsize(pulse.text, new android.text.TextPaint(text), 150f * density,
                TextUtils.TruncateAt.END).toString();
        float width = text.measureText(label) + 52f * density;
        float height = 41f * density;
        float gap = (8f + 18f * opacity) * density;
        float left = switch (anchor.edge) {
            case 0 -> anchor.x - width - gap;
            case 2 -> anchor.x + gap;
            default -> anchor.x - width / 2f;
        };
        float top = switch (anchor.edge) {
            case 1 -> anchor.y - height - gap;
            case 3 -> anchor.y + gap;
            default -> anchor.y - height / 2f;
        };
        left = Math.max(gap, Math.min(getWidth() - width - gap, left));
        top = Math.max(gap, Math.min(getHeight() - height - gap, top));
        canvas.save();
        canvas.translate(left, top);
        float scale = .9f + .1f * pulse.label.value;
        canvas.scale(scale, scale, width / 2f, height / 2f);
        fill.reset();
        fill.addRoundRect(0f, 0f, width, height, 17f * density, 17f * density, Path.Direction.CW);
        glass.draw(canvas, fill, tint, density, opacity * prefs.edgeIntensity);
        float blend = ButtonMorph.unit(pulse.iconMix.value);
        glyph.draw(canvas, pulse.prior, 21f * density, height / 2f, 9f * density, tint, opacity * (1f - blend));
        glyph.draw(canvas, pulse.icon, 21f * density, height / 2f, (7f + 2f * pulse.iconMix.value) * density,
                tint, opacity * blend);
        text.setAlpha(Math.round(255f * opacity));
        canvas.drawText(label, 38f * density, height / 2f - (text.ascent() + text.descent()) / 2f, text);
        canvas.restore();
    }
}
