package dev.novacain.arc.deskmode.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

import dev.novacain.arc.deskmode.logic.WeatherClient;

/**
 * Animated weather sky backdrop for Desk Mode.
 */
public final class SkyView extends View {
    private static final int COUNT = 92;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ridge = new Path();
    private final float[] x = new float[COUNT];
    private final float[] y = new float[COUNT];
    private final float[] size = new float[COUNT];
    private final long startedAt = SystemClock.uptimeMillis();

    private WeatherClient.Scene scene = WeatherClient.Scene.CLEAR;
    private boolean day;
    private boolean running;
    private Shader sky;
    private Shader glow;
    private int orbColor;
    private int farColor;
    private int nearColor;
    private float orbX;
    private float orbY;
    private float orbRadius;

    public SkyView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Random random = new Random(43);
        for (int i = 0; i < COUNT; i++) {
            x[i] = random.nextFloat();
            y[i] = random.nextFloat();
            size[i] = random.nextFloat();
        }
    }

    public void show(WeatherClient.Scene next, boolean light) {
        if (scene == next && day == light) return;
        scene = next;
        day = light;
        rebuild();
        invalidate();
    }

    public void running(boolean value) {
        running = value;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        rebuild();
    }

    private void rebuild() {
        float w = getWidth();
        float h = getHeight();
        if (w < 1 || h < 1) return;
        int horizon;
        switch (scene) {
            case SNOW:
                horizon = day ? 0xff649aad : 0xff334f71;
                break;
            case RAIN:
                horizon = day ? 0xff37696e : 0xff214b55;
                break;
            case STORM:
                horizon = 0xff514961;
                break;
            case FOG:
                horizon = day ? 0xff749a91 : 0xff415e61;
                break;
            case CLOUD:
                horizon = day ? 0xff536f85 : 0xff344961;
                break;
            default:
                horizon = day ? 0xff987459 : 0xff284456;
                break;
        }
        sky = new LinearGradient(
                0, 0, 0, h,
                new int[]{day ? 0xff122d3c : 0xff080f20, horizon, 0xff091723},
                new float[]{0f, 0.77f, 1f},
                Shader.TileMode.CLAMP
        );
        orbX = w * 0.62f;
        orbY = h * 0.36f;
        orbRadius = h * 0.21f;
        orbColor = day ? 0xfff9d4a9 : 0xffc4e3ed;
        int glowColor = day ? 0x66ffc99d : 0x4494d8ef;
        glow = new RadialGradient(orbX, orbY, orbRadius * 2.6f, glowColor, glowColor & 0xffffff, Shader.TileMode.CLAMP);
        farColor = day ? 0xff203c43 : 0xff162b3c;
        nearColor = 0xff0a1824;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (sky == null) return;
        float w = getWidth();
        float h = getHeight();
        boolean animate = ValueAnimator.areAnimatorsEnabled();
        float time = animate ? (SystemClock.uptimeMillis() - startedAt) / 1000f : 0f;
        paint.setShader(sky);
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        if (scene == WeatherClient.Scene.CLEAR || scene == WeatherClient.Scene.CLOUD) {
            if (!day) stars(c, w, h, time);
            paint.setShader(glow);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            paint.setColor(orbColor);
            paint.setAlpha(scene == WeatherClient.Scene.CLOUD ? 94 : 165);
            c.drawCircle(orbX, orbY, orbRadius, paint);
            if (scene == WeatherClient.Scene.CLOUD) veil(c, w, h, time);
        } else if (scene == WeatherClient.Scene.FOG) {
            veil(c, w, h, time);
        }

        mountains(c, w, h, 0.77f, farColor);
        mountains(c, w, h, 0.90f, nearColor);

        if (scene == WeatherClient.Scene.SNOW || scene == WeatherClient.Scene.RAIN || scene == WeatherClient.Scene.STORM) {
            precipitation(c, w, h, time);
        }
        if (scene == WeatherClient.Scene.STORM && time % 13f < 0.6f) {
            int alpha = Math.round(20 * (float) Math.sin(Math.PI * (time % 13f) / 0.6));
            c.drawColor((alpha << 24) | 0xaac7ff);
        }
        if (running && isShown() && animate) postInvalidateDelayed(33);
    }

    private void stars(Canvas c, float w, float h, float time) {
        for (int i = 0; i < COUNT; i++) {
            int alpha = 18 + (int) (48 * Math.pow(Math.sin(time * 0.5 + i), 2));
            paint.setColor((alpha << 24) | 0xe5f2ff);
            c.drawCircle(x[i] * w, y[i] * h * 0.74f, 0.6f + size[i] * h * 0.002f, paint);
        }
    }

    private void veil(Canvas c, float w, float h, float time) {
        boolean fog = scene == WeatherClient.Scene.FOG;
        for (int i = 0; i < 7; i++) {
            float cx = ((x[i] + time * (0.013f + size[i] * 0.005f)) % 1.5f - 0.25f) * w;
            float cy = h * ((fog ? 0.52f : 0.28f) + y[i] * 0.34f);
            paint.setColor(fog ? 0x1ecbe2da : 0x267d95a4);
            c.drawOval(cx - w * 0.40f, cy - h * 0.05f, cx + w * 0.40f, cy + h * 0.05f, paint);
        }
    }

    private void mountains(Canvas c, float w, float h, float baseline, int color) {
        float baseY = h * baseline;
        ridge.reset();
        ridge.moveTo(0, baseY + h * 0.04f);
        ridge.cubicTo(w * 0.15f, baseY - h * 0.15f, w * 0.26f, baseY - h * 0.10f, w * 0.43f, baseY + h * 0.01f);
        ridge.cubicTo(w * 0.64f, baseY + h * 0.15f, w * 0.80f, baseY - h * 0.17f, w, baseY - h * 0.09f);
        ridge.lineTo(w, h);
        ridge.lineTo(0, h);
        ridge.close();
        paint.setColor(color);
        c.drawPath(ridge, paint);
    }

    private void precipitation(Canvas c, float w, float h, float time) {
        boolean snow = scene == WeatherClient.Scene.SNOW;
        for (int i = 0; i < COUNT; i++) {
            float s = size[i];
            float speed = snow ? 0.05f + 0.11f * s : 0.72f + 0.66f * s;
            float py = (y[i] + time * speed) % 1f;
            float drift = snow ? 0.025f * (float) Math.sin(time * (0.3f + s) + i) : -0.20f * py;
            float px = ((x[i] + drift + 1f) % 1f) * w;
            float top = h * py;
            paint.setColor(((35 + (int) (s * 100)) << 24) | 0xcce9f3);
            if (snow) {
                c.drawCircle(px, top, h * (0.0016f + s * 0.005f), paint);
            } else {
                paint.setStrokeWidth(h * (0.0013f + 0.0020f * s));
                float length = h * (0.024f + 0.048f * s);
                c.drawLine(px, top, px - length * 0.29f, top + length, paint);
            }
        }
    }
}
