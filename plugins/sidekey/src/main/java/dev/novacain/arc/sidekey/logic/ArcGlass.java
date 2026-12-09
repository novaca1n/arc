package dev.novacain.arc.sidekey.logic;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * Renders a strict flat black/charcoal surface with a clean 1dp monochrome hairline border.
 * Zero gradient glow, zero colored rings.
 */
public final class ArcGlass {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public void draw(Canvas canvas, Path path, int fillColor, int borderColor, float density, float opacity) {
        float alpha = Math.max(0f, Math.min(1f, opacity));
        int fillAlpha = Math.round(alpha * 255f);
        if (fillAlpha == 0) return;

        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor((fillColor & 0x00FFFFFF) | (fillAlpha << 24));
        canvas.drawPath(path, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, density));
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor((borderColor & 0x00FFFFFF) | (fillAlpha << 24));
        canvas.drawPath(path, paint);
    }

    public void draw(Canvas canvas, Path path, int tint, float density, float opacity) {
        draw(canvas, path, ArcOverlayStyle.surface(tint), ArcOverlayStyle.CARD_BORDER, density, opacity);
    }
}
