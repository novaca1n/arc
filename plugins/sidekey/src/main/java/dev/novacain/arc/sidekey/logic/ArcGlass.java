package dev.novacain.arc.sidekey.logic;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

public final class ArcGlass {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    public void draw(Canvas canvas, Path path, int accent, float density, float opacity) {
        int alpha = Math.round(Math.max(0f, Math.min(1f, opacity)) * 235f);
        if (alpha == 0) return;
        path.computeBounds(bounds, true);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor((ArcOverlayStyle.surface(accent) & 0xFFFFFF) | (alpha << 24));
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(0xFFFFFFFF);
        paint.setShader(new LinearGradient(bounds.left, bounds.top, bounds.right, bounds.bottom + .01f,
                new int[] {0x96000000 | (accent & 0xFFFFFF), 0x28FFFFFF, 0x06000000 | (accent & 0xFFFFFF)},
                new float[] {0f, .52f, 1f}, Shader.TileMode.CLAMP));
        paint.setAlpha(Math.min(255, Math.round(alpha * 1.08f)));
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }
}
