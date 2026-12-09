package dev.novacain.arc.sidekey.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewConfiguration;

import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;
import dev.novacain.arc.sidekey.logic.ButtonMorph;
import dev.novacain.arc.sidekey.logic.LiquidPillGeometry;
import dev.novacain.arc.sidekey.logic.StickyMotion;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Hardware-accelerated SystemUI view rendering the Liquid Detach vertical black pill
 * with concave mercury-like bezel detachment, floating 9dp gap, hairline #242428 stroke,
 * and centered monochrome vector icons with action micro-motion.
 */
public final class SideKeyPulseView extends View implements Runnable {
    private static final long HOLD_WATCHDOG_MS = 3000L;

    private static final class Pulse {
        final StickyMotion emerge = new StickyMotion();
        final StickyMotion iconMix = new StickyMotion();
        final StickyMotion impulse = new StickyMotion();
        final StickyMotion holdAnim = new StickyMotion();
        long holdStarted;
        long iconChangedAt;
        long expires;
        String icon = "stock";
        String prior = "stock";
    }

    private final Pulse[] pulses = {new Pulse(), new Pulse(), new Pulse(), new Pulse()};
    private final LiquidPillGeometry.State geom = new LiquidPillGeometry.State();
    private final Path pillPath = new Path();
    private final Path bridgePath = new Path();
    private final Path unifiedPath = new Path();
    private final RectF pillRect = new RectF();
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SideKeyGlyph glyph = new SideKeyGlyph();
    private final Runnable onIdle;
    private final float density;
    private long lastFrame;
    SideKeyConfig prefs = new SideKeyConfig();

    public SideKeyPulseView(Context context, Runnable onIdle) {
        super(context);
        this.onIdle = onIdle;
        this.density = getResources().getDisplayMetrics().density;
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(ArcOverlayStyle.PURE_BLACK);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(Math.max(1f, density));
        borderPaint.setStrokeJoin(Paint.Join.ROUND);
        borderPaint.setColor(ArcOverlayStyle.PILL_BORDER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * Triggers or updates the floating vertical black pill for an executed action.
     * Rapid repeated calls pulse the existing pill cleanly without hiding it.
     */
    public void showAction(int kind, String icon) {
        if (kind < 0 || kind >= pulses.length) return;
        Pulse pulse = pulses[kind];
        long now = SystemClock.uptimeMillis();
        String nextIcon = (icon == null || icon.isEmpty()) ? defaultIconFor(kind) : icon;
        boolean alreadyVisible = pulse.emerge.value > 0.25f;

        pulse.prior = pulse.icon;
        pulse.icon = nextIcon;
        pulse.iconChangedAt = now;
        pulse.holdStarted = 0L;
        pulse.holdAnim.target = 0f;
        pulse.expires = now + LiquidPillGeometry.autoHideDelayMs(nextIcon);

        if (alreadyVisible) {
            // Elastic impulse on rapid press or hold completion without retracting
            pulse.iconMix.snap(0f);
            pulse.iconMix.target = 1f;
            pulse.impulse.value = 0.25f;
            pulse.impulse.velocity = 8.5f;
            pulse.impulse.target = 0f;
        } else {
            pulse.iconMix.snap(1f);
            pulse.impulse.snap(0f);
        }
        pulse.emerge.target = 1f;
        schedule();
    }

    /** Shows a live calibration preview of the floating black pill at the calibrated button position. */
    public void preview(int kind, String actionIcon) {
        if (kind < 0 || kind >= pulses.length) return;
        Pulse pulse = pulses[kind];
        long now = SystemClock.uptimeMillis();
        String icon = (actionIcon == null || actionIcon.isEmpty() || "stock".equals(actionIcon))
                ? defaultIconFor(kind) : actionIcon;
        boolean alreadyVisible = pulse.emerge.value > 0.25f;
        pulse.prior = pulse.icon;
        pulse.icon = icon;
        pulse.iconChangedAt = now;
        pulse.holdStarted = 0L;
        pulse.holdAnim.target = 0f;
        pulse.expires = now + 950L;
        if (alreadyVisible) {
            pulse.impulse.value = 0.2f;
            pulse.impulse.velocity = 6.0f;
            pulse.impulse.target = 0f;
            pulse.iconMix.snap(0f);
            pulse.iconMix.target = 1f;
        } else {
            pulse.iconMix.snap(1f);
        }
        pulse.emerge.target = 1f;
        schedule();
    }

    /** Handles physical key down / up feedback (including hold stretch while pressed). */
    public void press(int kind, boolean down) {
        if (kind < 0 || kind >= pulses.length) return;
        Pulse pulse = pulses[kind];
        long now = SystemClock.uptimeMillis();
        if (down) {
            if (pulse.emerge.value <= 0.15f) {
                pulse.icon = defaultIconFor(kind);
                pulse.prior = pulse.icon;
                pulse.iconMix.snap(1f);
            } else {
                // Already open (e.g. rapid taps): give a subtle elastic pulse
                pulse.impulse.value = 0.18f;
                pulse.impulse.velocity = 6.5f;
                pulse.impulse.target = 0f;
            }
            pulse.holdStarted = now;
            pulse.expires = Math.max(pulse.expires, now + HOLD_WATCHDOG_MS);
            pulse.emerge.target = 1f;
        } else {
            pulse.holdStarted = 0L;
            pulse.holdAnim.target = 0f;
            pulse.expires = Math.max(pulse.expires, now + 260L);
        }
        schedule();
    }

    private static String defaultIconFor(int kind) {
        return switch (kind) {
            case SideKeyConfig.VOLUME_UP -> "vol_up";
            case SideKeyConfig.VOLUME_DOWN -> "vol_down";
            case SideKeyConfig.POWER -> "power";
            default -> "stock";
        };
    }

    private void schedule() {
        removeCallbacks(this);
        if (lastFrame == 0L) lastFrame = SystemClock.uptimeMillis();
        postOnAnimation(this);
    }

    public void resetAll() {
        removeCallbacks(this);
        lastFrame = 0L;
        for (int i = 0; i < pulses.length; i++) {
            Pulse pulse = pulses[i];
            pulse.emerge.snap(0f);
            pulse.iconMix.snap(1f);
            pulse.impulse.snap(0f);
            pulse.holdAnim.snap(0f);
            pulse.holdStarted = 0L;
            pulse.iconChangedAt = 0L;
            pulse.expires = 0L;
            pulse.icon = defaultIconFor(i);
            pulse.prior = pulse.icon;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        resetAll();
        super.onDetachedFromWindow();
    }

    @Override
    public void run() {
        if (!isAttachedToWindow()) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.max(0.001f, Math.min(0.032f, (now - lastFrame) / 1000f));
        lastFrame = now;
        float elastic = SideKeyConfig.elasticity(prefs.elasticity);
        float longPressMs = Math.max(250f, ViewConfiguration.getLongPressTimeout());
        boolean active = false;

        for (Pulse pulse : pulses) {
            if (now >= pulse.expires) {
                pulse.emerge.target = 0f;
                pulse.holdStarted = 0L;
                pulse.holdAnim.target = 0f;
            } else if (pulse.holdStarted > 0L) {
                float holdRatio = Math.min(1f, (now - pulse.holdStarted) / longPressMs);
                pulse.holdAnim.target = holdRatio;
            }
            boolean microActive = pulse.iconChangedAt > 0L && (now - pulse.iconChangedAt) < 420L;
            active |= pulse.emerge.stepPanel(dt, elastic)
                    | pulse.iconMix.stepPanel(dt, elastic)
                    | pulse.impulse.stepPanel(dt, elastic)
                    | pulse.holdAnim.step(dt, elastic)
                    | (pulse.emerge.target != 0f)
                    | microActive;
        }
        invalidate();
        if (active) {
            postOnAnimation(this);
        } else {
            onIdle.run();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int rotation = getDisplay() == null ? 0 : getDisplay().getRotation();
        long now = SystemClock.uptimeMillis();
        for (int kind = 0; kind < pulses.length; kind++) {
            Pulse pulse = pulses[kind];
            if (pulse.emerge.value <= 0.002f) continue;

            ButtonMorph.Anchor anchor = ButtonMorph.anchor(
                    prefs.right[kind], prefs.y[kind], rotation, getWidth(), getHeight());
            LiquidPillGeometry.evaluate(
                    pulse.emerge.value,
                    pulse.holdAnim.value,
                    Math.max(0f, pulse.impulse.value),
                    density,
                    prefs.edgeSize,
                    geom
            );
            if (!geom.visible) continue;

            canvas.save();
            canvas.translate(anchor.x, anchor.y);
            canvas.rotate(anchor.edge * 90f);
            // Clip strictly to the visible screen interior (x <= 0)
            canvas.clipRect(-getWidth() - getHeight(), -getHeight(), 0f, getHeight());

            drawLiquidPill(canvas);
            drawPillIcon(canvas, anchor, pulse, now);
            canvas.restore();
        }
    }

    private void drawLiquidPill(Canvas canvas) {
        float halfH = geom.height * 0.5f;
        pillRect.set(geom.innerX, -halfH, geom.outerX, halfH);
        pillPath.reset();
        pillPath.addRoundRect(pillRect, geom.cornerRadius, geom.cornerRadius, Path.Direction.CW);

        Path silhouette = pillPath;
        if (geom.bridgeActive) {
            buildBridgePath();
            unifiedPath.reset();
            if (unifiedPath.op(pillPath, bridgePath, Path.Op.UNION)) {
                silhouette = unifiedPath;
            }
        }

        // Pure black #000000 fill
        canvas.drawPath(silhouette, fillPaint);

        // Crisp 1dp hairline border (#242428) clipped slightly inside x <= -0.5dp when attached to bezel
        canvas.save();
        if (geom.bridgeActive || geom.outerX > -0.5f * density) {
            canvas.clipRect(-getWidth() - getHeight(), -getHeight(), -0.5f * density, getHeight());
        }
        canvas.drawPath(silhouette, borderPaint);
        canvas.restore();
    }

    private void buildBridgePath() {
        bridgePath.reset();
        float bezelX = 0.5f * density; // slightly past bezel so union clips cleanly at x = 0
        float bY = geom.bezelHalfY;
        float jX = geom.pillJoinX;
        float jY = geom.pillJoinHalfY;
        float wX = geom.waistX;
        float wY = geom.waistHalfY;

        bridgePath.moveTo(bezelX, -bY);
        // Concave upper curve from bezel into pill outer flank
        bridgePath.cubicTo(
                wX * 0.45f, -bY * 0.72f,
                wX, -wY,
                jX, -jY
        );
        bridgePath.lineTo(jX, jY);
        // Concave lower curve back from pill outer flank to bezel
        bridgePath.cubicTo(
                wX, wY,
                wX * 0.45f, bY * 0.72f,
                bezelX, bY
        );
        bridgePath.close();
    }

    private void drawPillIcon(Canvas canvas, ButtonMorph.Anchor anchor, Pulse pulse, long now) {
        float alpha = geom.iconAlpha;
        if (alpha <= 0.01f) return;

        float elapsedSec = pulse.iconChangedAt > 0L ? (now - pulse.iconChangedAt) / 1000f : 1f;
        float rotDeg = LiquidPillGeometry.iconRotationDegrees(pulse.icon, elapsedSec);
        float shakePx = LiquidPillGeometry.iconShakeDp(pulse.icon, elapsedSec) * density;
        float popScale = LiquidPillGeometry.iconPopScale(pulse.icon, elapsedSec);

        float baseRadius = 11.5f * density * Math.max(0.75f, Math.min(1.35f, prefs.edgeSize)) * geom.iconScale;
        float blend = ButtonMorph.unit(pulse.iconMix.value);

        canvas.save();
        canvas.translate(geom.centerX, 0f);
        // Keep the icon upright in all 4 screen orientations
        canvas.rotate(-anchor.edge * 90f);

        if (blend < 0.99f && !pulse.prior.equals(pulse.icon)) {
            float outRadius = baseRadius * (0.86f + 0.14f * (1f - blend));
            glyph.draw(canvas, pulse.prior, 0f, 0f, outRadius, ArcOverlayStyle.TEXT_PRIMARY, alpha * (1f - blend));
        }

        canvas.translate(shakePx, 0f);
        canvas.rotate(rotDeg);
        float inRadius = baseRadius * (0.86f + 0.14f * blend) * popScale;
        glyph.draw(canvas, pulse.icon, 0f, 0f, inRadius, ArcOverlayStyle.TEXT_PRIMARY, alpha * blend);
        canvas.restore();
    }
}
