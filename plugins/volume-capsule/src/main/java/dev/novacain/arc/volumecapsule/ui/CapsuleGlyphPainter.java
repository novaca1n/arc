package dev.novacain.arc.volumecapsule.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import dev.novacain.arc.volumecapsule.logic.CapsuleGeometry;

/**
 * Draws SF-style stream glyphs (speaker with level waves / muted cross, bell, headphones, alarm).
 */
final class CapsuleGlyphPainter {
    enum GlyphKind { SPEAKER, BELL, HEADPHONES, ALARM }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF arc = new RectF();
    private float strokeW;

    CapsuleGlyphPainter() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void build(GlyphKind kind, float cx, float cy, float size) {
        path.reset();
        strokeW = 0.09f * size;
        switch (kind) {
            case BELL -> {
                float t = cy - 0.36f * size;
                float b = cy + 0.2f * size;
                path.moveTo(cx - 0.4f * size, b);
                path.cubicTo(cx - 0.3f * size, b - 0.08f * size, cx - 0.3f * size, cy, cx - 0.3f * size, cy - 0.08f * size);
                path.cubicTo(cx - 0.3f * size, t + 0.02f * size, cx - 0.16f * size, t, cx, t);
                path.cubicTo(cx + 0.16f * size, t, cx + 0.3f * size, t + 0.02f * size, cx + 0.3f * size, cy - 0.08f * size);
                path.cubicTo(cx + 0.3f * size, cy, cx + 0.3f * size, b - 0.08f * size, cx + 0.4f * size, b);
                path.close();
                path.addCircle(cx, cy + 0.32f * size, 0.09f * size, Path.Direction.CW);
            }
            case HEADPHONES -> {
                path.addRoundRect(cx - 0.46f * size, cy + 0.02f * size, cx - 0.24f * size, cy + 0.42f * size, 0.07f * size, 0.07f * size, Path.Direction.CW);
                path.addRoundRect(cx + 0.24f * size, cy + 0.02f * size, cx + 0.46f * size, cy + 0.42f * size, 0.07f * size, 0.07f * size, Path.Direction.CW);
            }
            case ALARM -> path.addCircle(cx, cy + 0.04f * size, 0.36f * size, Path.Direction.CW);
            default -> {
                path.addRoundRect(cx - 0.5f * size, cy - 0.15f * size, cx - 0.26f * size, cy + 0.15f * size, 0.04f * size, 0.04f * size, Path.Direction.CW);
                path.moveTo(cx - 0.3f * size, cy - 0.15f * size);
                path.lineTo(cx + 0.02f * size, cy - 0.4f * size);
                path.lineTo(cx + 0.02f * size, cy + 0.4f * size);
                path.lineTo(cx - 0.3f * size, cy + 0.15f * size);
                path.close();
            }
        }
    }

    void draw(Canvas canvas, GlyphKind kind, float cx, float cy, float size, int color, float alpha, boolean muted, float level) {
        paint.setColor(color);
        paint.setAlpha((int) (Color.alpha(color) * alpha));
        paint.setStyle(Paint.Style.FILL);
        if (kind == GlyphKind.ALARM) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokeW);
            canvas.drawPath(path, paint);
            canvas.drawLine(cx, cy + 0.04f * size, cx, cy - 0.16f * size, paint);
            canvas.drawLine(cx, cy + 0.04f * size, cx + 0.14f * size, cy + 0.12f * size, paint);
            return;
        }
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeW);
        if (kind == GlyphKind.HEADPHONES) {
            arc.set(cx - 0.4f * size, cy - 0.38f * size, cx + 0.4f * size, cy + 0.42f * size);
            canvas.drawArc(arc, 180, 180, false, paint);
        } else if (kind == GlyphKind.SPEAKER) {
            int waves = CapsuleGeometry.waveCount(muted, level);
            if (waves == 0) {
                canvas.drawLine(cx + 0.14f * size, cy - 0.16f * size, cx + 0.46f * size, cy + 0.16f * size, paint);
                canvas.drawLine(cx + 0.46f * size, cy - 0.16f * size, cx + 0.14f * size, cy + 0.16f * size, paint);
            } else {
                for (int i = 0; i < waves; i++) {
                    float rr = (0.17f + 0.14f * i) * size;
                    arc.set(cx + 0.04f * size - rr, cy - rr, cx + 0.04f * size + rr, cy + rr);
                    canvas.drawArc(arc, -42, 84, false, paint);
                }
            }
        }
    }
}
