package dev.novacain.arc.sidekey.overlay;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Pure monochrome vector glyphs centered inside the Liquid Detach vertical black pill.
 * Normalized to a [-10, +10] design grid.
 */
final class SideKeyGlyph {
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    SideKeyGlyph() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        fillPaint.setStyle(Paint.Style.FILL);
    }

    void draw(Canvas c, String key, float cx, float cy, float radiusPx, int color, float opacity) {
        if (opacity <= 0.01f || radiusPx <= 0.5f) return;
        int alpha = Math.max(0, Math.min(255, Math.round(255f * opacity)));
        if (alpha == 0) return;

        c.save();
        c.translate(cx, cy);
        c.scale(radiusPx / 10f, radiusPx / 10f);

        int argb = (color & 0x00FFFFFF) | (alpha << 24);
        strokePaint.setColor(argb);
        strokePaint.setStrokeWidth(1.75f);
        fillPaint.setColor(argb);

        String k = key == null ? "stock" : key;
        switch (k) {
            case "ringer_sound" -> drawBellSound(c);
            case "ringer_vibrate" -> drawVibrate(c);
            case "ringer_silent" -> drawBellSilent(c);
            case "torch_on" -> drawTorchFilled(c);
            case "torch", "torch_off" -> drawTorchOutline(c, "torch_off".equals(k));
            case "media_pause" -> drawPause(c);
            case "media", "media_play" -> drawPlay(c);
            case "camera" -> drawCamera(c);
            case "screenshot", "screen_clips" -> drawScreenshot(c);
            case "vol_up" -> drawPlus(c);
            case "vol_down" -> drawMinus(c);
            case "power" -> drawPower(c);
            case "error" -> drawError(c);
            default -> drawStockMark(c);
        }
        c.restore();
    }

    private void drawBellBase(Canvas c, boolean filled) {
        path.reset();
        path.moveTo(-5.8f, 4.2f);
        path.lineTo(-4.4f, 2.2f);
        path.lineTo(-4.4f, -1.4f);
        rect.set(-4.4f, -6.2f, 4.4f, 2.6f);
        path.arcTo(rect, 180f, 180f, false);
        path.lineTo(4.4f, 2.2f);
        path.lineTo(5.8f, 4.2f);
        path.close();
        if (filled) {
            c.drawPath(path, fillPaint);
        } else {
            c.drawPath(path, strokePaint);
        }
        // Bell top knob
        c.drawLine(0f, -6.2f, 0f, -7.6f, strokePaint);
        // Bell clapper
        rect.set(-2.0f, 4.2f, 2.0f, 7.8f);
        c.drawArc(rect, 12f, 156f, false, strokePaint);
    }

    private void drawBellSound(Canvas c) {
        drawBellBase(c, false);
        // Symmetric sound arcs on left and right
        rect.set(-9.4f, -5.6f, -3.6f, 2.6f);
        c.drawArc(rect, 140f, 80f, false, strokePaint);
        rect.set(3.6f, -5.6f, 9.4f, 2.6f);
        c.drawArc(rect, -40f, 80f, false, strokePaint);
    }

    private void drawVibrate(Canvas c) {
        // Phone body + symmetric vibration wave lines
        rect.set(-3.6f, -6.8f, 3.6f, 6.8f);
        c.drawRoundRect(rect, 1.8f, 1.8f, strokePaint);
        line(c, -6.4f, -4.4f, -8.2f, -1.6f, -6.4f, 1.6f, -8.2f, 4.4f);
        line(c, 6.4f, -4.4f, 8.2f, -1.6f, 6.4f, 1.6f, 8.2f, 4.4f);
    }

    private void drawBellSilent(Canvas c) {
        drawBellBase(c, false);
        // Crisp diagonal slash
        line(c, -7.6f, -7.2f, 7.6f, 7.2f);
    }

    private void drawTorchFilled(Canvas c) {
        // Solid filled white flashlight + crisp rays
        path.reset();
        path.moveTo(-5.2f, -4.4f);
        path.lineTo(5.2f, -4.4f);
        path.lineTo(3.0f, -0.4f);
        path.lineTo(2.4f, 1.4f);
        path.lineTo(2.4f, 8.4f);
        path.lineTo(-2.4f, 8.4f);
        path.lineTo(-2.4f, 1.4f);
        path.lineTo(-3.0f, -0.4f);
        path.close();
        c.drawPath(path, fillPaint);
        // Clean light rays above the lens
        strokePaint.setStrokeWidth(1.55f);
        line(c, 0f, -7.0f, 0f, -9.2f);
        line(c, -4.8f, -6.6f, -6.4f, -8.4f);
        line(c, 4.8f, -6.6f, 6.4f, -8.4f);
    }

    private void drawTorchOutline(Canvas c, boolean slashed) {
        path.reset();
        path.moveTo(-5.2f, -6.6f);
        path.lineTo(5.2f, -6.6f);
        path.lineTo(3.0f, -2.2f);
        path.lineTo(2.4f, -0.2f);
        path.lineTo(2.4f, 7.8f);
        path.lineTo(-2.4f, 7.8f);
        path.lineTo(-2.4f, -0.2f);
        path.lineTo(-3.0f, -2.2f);
        path.close();
        c.drawPath(path, strokePaint);
        line(c, -3.2f, -2.2f, 3.2f, -2.2f);
        if (slashed) {
            line(c, -7.6f, -7.2f, 7.6f, 7.2f);
        }
    }

    private void drawPlay(Canvas c) {
        // Optically centered filled play triangle with soft rounded feel
        path.reset();
        path.moveTo(-4.8f, -7.2f);
        path.lineTo(6.8f, 0f);
        path.lineTo(-4.8f, 7.2f);
        path.close();
        c.drawPath(path, fillPaint);
    }

    private void drawPause(Canvas c) {
        rect.set(-5.6f, -7.0f, -1.8f, 7.0f);
        c.drawRoundRect(rect, 1.3f, 1.3f, fillPaint);
        rect.set(1.8f, -7.0f, 5.6f, 7.0f);
        c.drawRoundRect(rect, 1.3f, 1.3f, fillPaint);
    }

    private void drawCamera(Canvas c) {
        rect.set(-8.2f, -4.6f, 8.2f, 6.6f);
        c.drawRoundRect(rect, 2.2f, 2.2f, strokePaint);
        line(c, -3.6f, -4.6f, -2.2f, -7.4f, 2.2f, -7.4f, 3.6f, -4.6f);
        c.drawCircle(0f, 1.0f, 3.0f, strokePaint);
    }

    private void drawScreenshot(Canvas c) {
        line(c, -8.2f, -3.2f, -8.2f, -8.2f, -3.2f, -8.2f);
        line(c, 3.2f, -8.2f, 8.2f, -8.2f, 8.2f, -3.2f);
        line(c, 8.2f, 3.2f, 8.2f, 8.2f, 3.2f, 8.2f);
        line(c, -3.2f, 8.2f, -8.2f, 8.2f, -8.2f, 3.2f);
        c.drawCircle(0f, 0f, 2.2f, fillPaint);
    }

    private void drawPlus(Canvas c) {
        line(c, -5.5f, 0f, 5.5f, 0f);
        line(c, 0f, -5.5f, 0f, 5.5f);
    }

    private void drawMinus(Canvas c) {
        line(c, -5.5f, 0f, 5.5f, 0f);
    }

    private void drawPower(Canvas c) {
        rect.set(-6.0f, -5.2f, 6.0f, 6.8f);
        c.drawArc(rect, -52f, 284f, false, strokePaint);
        line(c, 0f, -7.4f, 0f, -1.2f);
    }

    private void drawError(Canvas c) {
        c.drawCircle(0f, 0f, 7.8f, strokePaint);
        line(c, 0f, -3.6f, 0f, 1.2f);
        c.drawCircle(0f, 4.4f, 0.9f, fillPaint);
    }

    private void drawStockMark(Canvas c) {
        // Minimalist vertical pill glyph representing the physical side key
        rect.set(-2.4f, -5.8f, 2.4f, 5.8f);
        c.drawRoundRect(rect, 2.4f, 2.4f, fillPaint);
    }

    private void line(Canvas canvas, float... xy) {
        path.reset();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) {
            path.lineTo(xy[i], xy[i + 1]);
        }
        canvas.drawPath(path, strokePaint);
    }
}
