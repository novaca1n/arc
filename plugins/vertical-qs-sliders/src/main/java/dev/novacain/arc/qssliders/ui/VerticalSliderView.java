package dev.novacain.arc.qssliders.ui;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.LiquidState;
import com.novacain.arc.sdk.services.SymbolResolver;

import dev.novacain.arc.qssliders.logic.QsSymbols;
import dev.novacain.arc.qssliders.logic.SliderMath;

/**
 * 1x2 vertical pill slider view for QS Brightness and Media Volume.
 */
@SuppressLint("ViewConstructor")
public final class VerticalSliderView extends View {
    private final boolean bright;
    private final ClassLoader sysuiCl;
    private final SymbolResolver symbols;
    private final LiquidState liquidState;
    private final ArcLogger logger;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final int trackColorId;
    private final int fillColorId;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();

    private float value;
    private float downY;
    private float downValue;
    private int lastStep = -1;
    private boolean handedOff;
    private BroadcastReceiver volReceiver;
    private ContentObserver brObserver;

    private final Runnable longPress = () -> {
        handedOff = true;
        setPressed(false);
        animate().scaleX(1f).scaleY(1f).setDuration(150).start();
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(false);
            if (getParent() instanceof View) ((View) getParent()).performLongClick();
        }
    };

    public VerticalSliderView(
            Context context,
            boolean bright,
            ClassLoader sysuiCl,
            SymbolResolver symbols,
            LiquidState liquidState,
            ArcLogger logger
    ) {
        super(context);
        this.bright = bright;
        this.sysuiCl = sysuiCl;
        this.symbols = symbols;
        this.liquidState = liquidState;
        this.logger = logger;
        this.trackColorId = getResources().getIdentifier("brightness_color_background", "color", context.getPackageName());
        this.fillColorId = getResources().getIdentifier("brightness_color_foreground", "color", context.getPackageName());
        icon.setStyle(Paint.Style.STROKE);
        icon.setStrokeCap(Paint.Cap.ROUND);
        icon.setStrokeJoin(Paint.Join.ROUND);
        boolean russian = "ru".equals(context.getResources().getConfiguration().getLocales().get(0).getLanguage());
        setContentDescription(bright ? (russian ? "Яркость" : "Brightness") : (russian ? "Громкость" : "Volume"));
    }

    private int color(int id, int fallback) {
        return id != 0 ? getContext().getColor(id) : fallback;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        read();
        if (bright) {
            brObserver = new ContentObserver(main) {
                @Override
                public void onChange(boolean selfChange) {
                    if (!isPressed()) read();
                }
            };
            getContext().getContentResolver().registerContentObserver(Settings.System.getUriFor("screen_brightness_float"), false, brObserver);
            getContext().getContentResolver().registerContentObserver(Settings.System.getUriFor("screen_brightness"), false, brObserver);
        } else {
            volReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!isPressed()) read();
                }
            };
            getContext().registerReceiver(volReceiver, new IntentFilter("android.media.VOLUME_CHANGED_ACTION"), Context.RECEIVER_EXPORTED);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        try {
            if (brObserver != null) getContext().getContentResolver().unregisterContentObserver(brObserver);
            if (volReceiver != null) getContext().unregisterReceiver(volReceiver);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE && !isPressed()) read();
    }

    private float[] brightnessRange() {
        try {
            Object info = XposedHelpers.callMethod(getContext().getDisplay(), "getBrightnessInfo");
            return new float[]{
                    XposedHelpers.getFloatField(info, "brightness"),
                    XposedHelpers.getFloatField(info, "brightnessMinimum"),
                    XposedHelpers.getFloatField(info, "brightnessMaximum")
            };
        } catch (Throwable t) {
            return null;
        }
    }

    private void read() {
        try {
            if (bright) {
                float[] r = brightnessRange();
                Class<?> utils = symbols.resolveClass(QsSymbols.BRIGHTNESS_UTILS, sysuiCl, null);
                if (r != null && utils != null) {
                    int gamma = (Integer) XposedHelpers.callStaticMethod(utils, "convertLinearToGammaFloat", r[0], r[1], r[2]);
                    value = SliderMath.gammaToNormalized(gamma);
                }
            } else {
                AudioManager am = getContext().getSystemService(AudioManager.class);
                if (am != null) {
                    value = SliderMath.volumeToNormalized(
                            am.getStreamVolume(AudioManager.STREAM_MUSIC),
                            am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    );
                }
            }
        } catch (Throwable t) {
            logger.w("vertical-qs-sliders read failed", t);
        }
        invalidate();
    }

    private void write(boolean done) {
        try {
            if (bright) {
                float[] r = brightnessRange();
                Class<?> utils = symbols.resolveClass(QsSymbols.BRIGHTNESS_UTILS, sysuiCl, null);
                if (r == null || utils == null) return;
                float linear = (Float) XposedHelpers.callStaticMethod(
                        utils, "convertGammaToLinearFloat", SliderMath.normalizedToGamma(value), r[1], r[2]
                );
                DisplayManager dm = getContext().getSystemService(DisplayManager.class);
                int id = getContext().getDisplay().getDisplayId();
                XposedHelpers.callMethod(dm, done ? "setBrightness" : "setTemporaryBrightness", id, linear);
                int step = SliderMath.brightnessHapticStep(value);
                if (step != lastStep) {
                    lastStep = step;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            } else {
                AudioManager am = getContext().getSystemService(AudioManager.class);
                if (am == null) return;
                int v = SliderMath.normalizedToVolume(value, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                if (v != lastStep) {
                    lastStep = v;
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            }
        } catch (Throwable t) {
            logger.w("vertical-qs-sliders write failed", t);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                handedOff = false;
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                setPressed(true);
                downY = e.getY();
                downValue = value;
                lastStep = -1;
                animate().scaleX(1.03f).scaleY(1.03f).setDuration(120).start();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (handedOff) return false;
                if (Math.abs(e.getY() - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    removeCallbacks(longPress);
                }
                value = SliderMath.dragValue(downValue, downY, e.getY(), getHeight());
                write(false);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                if (handedOff) return false;
                setPressed(false);
                write(true);
                animate().scaleX(1f).scaleY(1f).setDuration(220).start();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void claimTile() {
        if (!(getParent() instanceof View)) return;
        View t = (View) getParent();
        if (t.getBackground() != null) t.setBackground(null);
        if (t.getPaddingLeft() != 0 || t.getPaddingTop() != 0 || t.getPaddingRight() != 0 || t.getPaddingBottom() != 0) {
            t.setPadding(0, 0, 0, 0);
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        claimTile();
        float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f;
        int trackCol = color(trackColorId, 0xFF2A2A2E);
        boolean liquidActive = liquidState != null && liquidState.isActive(LiquidState.DEFAULT_SCOPE);
        track.setColor(liquidActive ? (trackCol & 0x00FFFFFF) | 0x66000000 : trackCol);
        fill.setColor(color(fillColorId, 0xFFE6E6EA));
        rect.set(0, 0, w, h);

        clip.reset();
        clip.addRoundRect(rect, r, r, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        cv.drawRect(rect, track);
        float top = h * (1f - value);
        cv.drawRect(0, top, w, h, fill);
        cv.restore();

        float cx = w / 2f, cy = h - Math.min(w, h) * 0.30f;
        float s = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 11f, getResources().getDisplayMetrics());
        icon.setColor(cy > top ? trackCol : fill.getColor());
        icon.setStrokeWidth(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 2.2f, getResources().getDisplayMetrics()));
        if (bright) drawSun(cv, cx, cy, s);
        else drawSpeaker(cv, cx, cy, s);
    }

    private void drawSun(Canvas cv, float cx, float cy, float s) {
        cv.drawCircle(cx, cy, s * 0.42f, icon);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i;
            float c = (float) Math.cos(a), sn = (float) Math.sin(a);
            cv.drawLine(cx + c * s * 0.72f, cy + sn * s * 0.72f, cx + c * s, cy + sn * s, icon);
        }
    }

    private void drawSpeaker(Canvas cv, float cx, float cy, float s) {
        Path p = new Path();
        float x0 = cx - s * 0.85f;
        p.moveTo(x0, cy - s * 0.3f);
        p.lineTo(x0 + s * 0.4f, cy - s * 0.3f);
        p.lineTo(x0 + s * 0.85f, cy - s * 0.7f);
        p.lineTo(x0 + s * 0.85f, cy + s * 0.7f);
        p.lineTo(x0 + s * 0.4f, cy + s * 0.3f);
        p.lineTo(x0, cy + s * 0.3f);
        p.close();
        cv.drawPath(p, icon);
        RectF a = new RectF();
        for (float k : new float[]{0.45f, 0.85f}) {
            a.set(cx + s * 0.1f - s * k, cy - s * k, cx + s * 0.1f + s * k, cy + s * k);
            if (value > (k < 0.5f ? 0.01f : 0.5f)) cv.drawArc(a, -45, 90, false, icon);
        }
    }
}
