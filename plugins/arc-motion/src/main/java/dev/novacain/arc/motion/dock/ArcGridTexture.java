package dev.novacain.arc.motion.dock;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;

/**
 * Fallback AGSL coordinate grid texture for non-live-mirror projection layers.
 */
public final class ArcGridTexture {
    private final RuntimeShader shader = new RuntimeShader("""
            uniform float2 origin;
            uniform float2 extent;
            uniform float taper;
            uniform float skew;
            uniform float bow;
            uniform float radius;
            uniform float4 crop;

            half4 main(float2 point) {
                float2 uv = (point - origin) / extent;
                float span = mix(1.0 + taper, 1.0 - taper, uv.y);
                float shift = skew * (0.5 - uv.y) + 4.0 * bow * uv.y * (1.0 - uv.y);
                float2 p = float2(0.5 + (uv.x - 0.5 - shift) / span, uv.y * (1.0 - taper) / span);
                float2 rect = abs((p - 0.5) * extent) - extent * 0.5 + radius;
                if (any(lessThan(p, float2(0.0))) || any(greaterThan(p, float2(1.0))) ||
                        length(max(rect, float2(0.0))) > radius) return half4(0.0);
                p = mix(crop.xy, crop.zw, p);
                float2 cell = abs(fract(p * float2(8.0, 14.0) + 0.5) - 0.5);
                bool line = min(cell.x, cell.y) < 0.018;
                half3 color = (p.y < 0.5) ? half3(0.08, 0.15, 0.24) : half3(0.14, 0.09, 0.20);
                if (line) color = half3(0.40, 0.63, 0.76);
                if (distance(p, float2(0.5, 0.5)) < 0.035) color = half3(0.99, 0.77, 0.26);
                return half4(color, 1.0);
            }
            """);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ArcGridTexture() {
        paint.setShader(shader);
    }

    public void draw(Canvas canvas, RectF frame, float taper, float radius, RectF crop, float opacity, float skew, float bow) {
        if (frame.isEmpty()) return;
        shader.setFloatUniform("origin", frame.left, frame.top);
        shader.setFloatUniform("extent", frame.width(), frame.height());
        shader.setFloatUniform("taper", taper);
        shader.setFloatUniform("skew", skew);
        shader.setFloatUniform("bow", bow);
        shader.setFloatUniform("radius", radius);
        if (crop == null) shader.setFloatUniform("crop", 0f, 0f, 1f, 1f);
        else shader.setFloatUniform("crop", crop.left, crop.top, crop.right, crop.bottom);
        float margin = frame.width() * ((Math.abs(taper) + Math.abs(skew)) / 2f + Math.abs(bow));
        paint.setAlpha(Math.round(255f * opacity));
        canvas.drawRect(frame.left - margin, frame.top, frame.right + margin, frame.bottom, paint);
    }
}
