package dev.novacain.arc.sidekey.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.WindowInsets;

import dev.novacain.arc.sidekey.logic.ButtonMorph;
import dev.novacain.arc.sidekey.logic.ButtonMorphDrawing;
import dev.novacain.arc.sidekey.logic.FrameSpring;
import dev.novacain.arc.sidekey.logic.SideKeyPlayerLayout;
import dev.novacain.arc.sidekey.logic.StickyMotion;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Pure-Canvas edge pulse and docked action pill rendered inside a non-touchable trusted overlay.
 */
public final class SideKeyPulseView extends View implements Runnable {
    private final Runnable onIdle;
    final FrameSpring[] springs = {new FrameSpring(), new FrameSpring(), new FrameSpring(), new FrameSpring()};
    final StickyMotion[] messageSprings = {new StickyMotion(), new StickyMotion(), new StickyMotion(), new StickyMotion()};
    final FrameSpring[] trails = {new FrameSpring(), new FrameSpring(), new FrameSpring(), new FrameSpring()};
    final long[] hideAt = new long[4];
    final long[] messageUntil = new long[4];
    final StaticLayout[] messages = new StaticLayout[4];
    final String[] icons = new String[4];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final ButtonMorphDrawing outline = new ButtonMorphDrawing();
    private final ButtonMorph.Frame morph = new ButtonMorph.Frame();
    private final float d;
    private final int accent;
    SideKeyConfig prefs = new SideKeyConfig();
    boolean attached;
    private long last;

    public SideKeyPulseView(Context context, Runnable onIdle) {
        super(context);
        this.onIdle = onIdle;
        d = getResources().getDisplayMetrics().density;
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, getResources().getDisplayMetrics()));
        textPaint.setColor(Color.WHITE);
        accent = context.getColor(android.R.color.system_accent1_200);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void showMessage(int kind, String message, String action) {
        messages[kind] = StaticLayout.Builder.obtain(message, 0, message.length(), textPaint, Math.round(68f * d))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setMaxLines(3)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build();
        icons[kind] = action;
        messageUntil[kind] = SystemClock.uptimeMillis() + 1700L;
        messageSprings[kind].target = 1f;
        press(kind, true);
    }

    public void press(int kind, boolean down) {
        long now = SystemClock.uptimeMillis();
        if (messageUntil[kind] <= now) {
            messageUntil[kind] = 0L;
            messages[kind] = null;
        }
        springs[kind].target = 1f;
        hideAt[kind] = Math.max(messageUntil[kind], now + (down ? 800L : 160L));
        removeCallbacks(this);
        if (last == 0L) last = now;
        postOnAnimation(this);
    }

    public void resetAll() {
        for (FrameSpring spring : springs) spring.snap(0f);
        for (FrameSpring spring : trails) spring.snap(0f);
        for (StickyMotion spring : messageSprings) spring.snap(0f);
        for (int i = 0; i < 4; i++) {
            messageUntil[i] = 0L;
            hideAt[i] = 0L;
            messages[i] = null;
        }
        last = 0L;
        removeCallbacks(this);
    }

    @Override
    public void run() {
        if (!attached) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.max(0.001f, Math.min(0.032f, (now - last) / 1000f));
        last = now;
        boolean active = false;
        float e = SideKeyConfig.elasticity(prefs.elasticity);
        for (int i = 0; i < 4; i++) {
            if (now >= hideAt[i]) springs[i].target = 0f;
            active |= springs[i].step(dt, 240f - 55f * e, 0.98f - 0.10f * e) | springs[i].target != 0f;
            trails[i].target = springs[i].value;
            active |= trails[i].step(dt, 120f, 0.96f);
            StickyMotion msg = messageSprings[i];
            if (now >= messageUntil[i]) msg.target = 0f;
            boolean moving = msg.stepPanel(dt, e);
            if (msg.target == 0f && msg.value <= 0f) {
                msg.snap(0f);
            } else {
                active |= moving || msg.target != 0f;
            }
        }
        invalidate();
        if (active) {
            postOnAnimation(this);
        } else {
            last = 0L;
            onIdle.run();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int rotation = getDisplay() == null ? 0 : getDisplay().getRotation();
        for (int i = 0; i < 4; i++) {
            float value = Math.max(0f, Math.min(1f, springs[i].value));
            float messageValue = ButtonMorph.springProgress(messageSprings[i].value);
            if (value <= 0.001f && messageValue <= 0.001f && trails[i].value <= 0.001f) continue;
            ButtonMorph.Anchor anchor = ButtonMorph.anchor(prefs.right[i], prefs.y[i], rotation, getWidth(), getHeight());
            canvas.save();
            canvas.translate(anchor.x, anchor.y);
            canvas.rotate(anchor.edge * 90f);
            float pulseOpacity = 1f - ButtonMorph.phase(messageValue, 0.12f, 0.58f);
            for (int layer = 0; layer < 2; layer++) {
                float flow = layer == 1 ? value : Math.max(0f, Math.min(1f, trails[i].value));
                float eased = flow * flow * (3f - 2f * flow);
                float depth = (layer == 1 ? 11.5f : 14f) * d * eased;
                float half = (layer == 1 ? 52f : 61f) * d;
                path.reset();
                path.moveTo(0f, -half);
                path.cubicTo(0f, -half * 0.45f, -depth, -half * 0.46f, -depth, 0f);
                path.cubicTo(-depth, half * 0.46f, 0f, half * 0.45f, 0f, half);
                path.close();
                paint.setColor(Color.BLACK);
                paint.setAlpha(Math.round((layer == 1 ? 222f : 20f) * eased * pulseOpacity));
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(path, paint);
            }
            paint.setAlpha(255);
            canvas.restore();
            if (messages[i] != null) drawPanel(canvas, anchor, rotation, i, messageValue);
        }
    }

    private void drawPanel(Canvas c, ButtonMorph.Anchor anchor, int rotation, int kind, float value) {
        if (value <= 0.001f) return;
        StaticLayout message = messages[kind];
        WindowInsets insets = getRootWindowInsets();
        Insets safe = insets == null ? Insets.NONE
                : insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        SideKeyPlayerLayout.Bounds bounds = SideKeyPlayerLayout.place(
                prefs.right[kind], prefs.y[kind], rotation,
                getWidth(), getHeight(),
                Math.round(84f * d),
                Math.max(Math.round(98f * d), message.getHeight() + Math.round(48f * d)),
                safe.left, safe.top, safe.right, safe.bottom, 0
        );
        morph.setDocked(anchor, bounds.x, bounds.y, bounds.width, bounds.height, value, d, 22f * d);
        outline.update(anchor.edge, morph);
        paint.setColor(Color.BLACK);
        paint.setStyle(Paint.Style.FILL);
        c.drawPath(outline.path, paint);
        c.save();
        c.clipPath(outline.path);
        c.translate(morph.left + (morph.width - bounds.width) / 2f, morph.top + (morph.height - bounds.height) / 2f);
        float iconReveal = ButtonMorph.phase(value, 0.33f, 0.78f);
        float textReveal = ButtonMorph.phase(value, 0.5f, 0.94f);
        float textTop = (bounds.height - message.getHeight() + 34f * d) / 2f;
        paint.setColor(accent);
        paint.setAlpha(Math.round(255f * iconReveal));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * d);
        paint.setStrokeCap(Paint.Cap.ROUND);
        drawIcon(c, bounds.width / 2f, textTop - 18f * d + 4f * d * (1f - iconReveal), icons[kind]);
        c.translate((bounds.width - message.getWidth()) / 2f, textTop + 6f * d * (1f - textReveal));
        textPaint.setAlpha(Math.round(255f * textReveal));
        message.draw(c);
        paint.setAlpha(255);
        c.restore();
    }

    private void drawIcon(Canvas c, float x, float y, String action) {
        float s = 10f * d;
        switch (action == null ? "" : action) {
            case "error" -> {
                c.drawLine(x - 6f * d, y - 6f * d, x + 6f * d, y + 6f * d, paint);
                c.drawLine(x + 6f * d, y - 6f * d, x - 6f * d, y + 6f * d, paint);
            }
            case "camera" -> {
                c.drawRoundRect(x - s, y - s * 0.7f, x + s, y + s * 0.7f, 3f * d, 3f * d, paint);
                c.drawCircle(x, y, 4f * d, paint);
            }
            case "torch" -> {
                c.drawLine(x - 6f * d, y - s, x + 6f * d, y - s, paint);
                c.drawLine(x - 6f * d, y - s, x - 3f * d, y, paint);
                c.drawLine(x + 6f * d, y - s, x + 3f * d, y, paint);
                c.drawRect(x - 3f * d, y, x + 3f * d, y + s, paint);
            }
            case "media" -> {
                c.drawLine(x - 5f * d, y - 8f * d, x - 5f * d, y + 8f * d, paint);
                c.drawLine(x + 5f * d, y - 8f * d, x + 5f * d, y + 8f * d, paint);
            }
            case "screenshot" -> {
                c.drawRoundRect(x - 7f * d, y - s, x + 7f * d, y + s, 3f * d, 3f * d, paint);
                c.drawLine(x - 3f * d, y + 6f * d, x + 3f * d, y + 6f * d, paint);
            }
            case "ringer_vibrate" -> {
                c.drawRoundRect(x - 4f * d, y - 8f * d, x + 4f * d, y + 8f * d, 1.8f * d, 1.8f * d, paint);
                for (int side = -1; side <= 1; side += 2) {
                    path.reset();
                    path.moveTo(x + side * 7f * d, y - 7f * d);
                    path.lineTo(x + side * 10f * d, y - 3.5f * d);
                    path.lineTo(x + side * 7f * d, y);
                    path.lineTo(x + side * 10f * d, y + 3.5f * d);
                    path.lineTo(x + side * 7f * d, y + 7f * d);
                    c.drawPath(path, paint);
                }
            }
            case "ringer_sound", "ringer_silent" -> {
                path.reset();
                path.moveTo(x - 10f * d, y - 4f * d);
                path.lineTo(x - 6f * d, y - 4f * d);
                path.lineTo(x, y - 9f * d);
                path.lineTo(x, y + 9f * d);
                path.lineTo(x - 6f * d, y + 4f * d);
                path.lineTo(x - 10f * d, y + 4f * d);
                path.close();
                c.drawPath(path, paint);
                if ("ringer_sound".equals(action)) {
                    c.drawArc(x - 4f * d, y - 5f * d, x + 6f * d, y + 5f * d, -55f, 110f, false, paint);
                    c.drawArc(x - 8f * d, y - 9f * d, x + 10f * d, y + 9f * d, -55f, 110f, false, paint);
                } else {
                    c.drawLine(x + 4f * d, y - 4f * d, x + 10f * d, y + 4f * d, paint);
                    c.drawLine(x + 10f * d, y - 4f * d, x + 4f * d, y + 4f * d, paint);
                }
            }
            default -> {
                c.drawLine(x - 7f * d, y, x - 2f * d, y + 5f * d, paint);
                c.drawLine(x - 2f * d, y + 5f * d, x + 8f * d, y - 6f * d, paint);
            }
        }
    }
}
