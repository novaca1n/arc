package dev.novacain.arc.gravity.hooks;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;

import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import dev.novacain.arc.gravity.logic.GravitySimulation;
import dev.novacain.arc.gravity.logic.PhysicsWorld;
import dev.novacain.arc.gravity.prefs.GravityConfig;

/**
 * Runtime controller for Home Screen Gravity: sensors, Choreographer loop, touch grab/throw, and spring return.
 */
public final class GravityController {
    private static final float PPM = GravitySimulation.PPM;
    private static final float DT = GravitySimulation.DT;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final GravitySimulation.ShakeDetector shakeDetector = new GravitySimulation.ShakeDetector();
    private final GravitySimulation.SleepMonitor sleepMonitor = new GravitySimulation.SleepMonitor();
    private final Matrix matrix = new Matrix();
    private final int[] locationBuf = new int[2];
    private final List<View> views = new ArrayList<>();
    private final List<ViewGroup> unclipped = new ArrayList<>();
    private final List<boolean[]> clipWas = new ArrayList<>();
    private final ArcLogger logger;

    private volatile GravityConfig config;
    private WeakReference<Activity> launcherRef = new WeakReference<>(null);
    private Object normalState;
    private SensorManager sensorManager;
    private Sensor accelSensor;
    private Sensor gravitySensor;
    private boolean shakeRegistered;
    private boolean gravityRegistered;
    private boolean resumed;

    private PhysicsWorld world;
    private float[] ox, oy, lx, ly;
    private boolean active;
    private boolean returning;
    private long lastFrameNs;
    private float accum;
    private float sgx;
    private float sgy = 9.8f;
    private ValueAnimator returnAnimator;

    private int grabIndex = -1;
    private float fingerX, fingerY, downX, downY, grabLocalX, grabLocalY;
    private long downTimeMs;
    private VelocityTracker velocityTracker;

    public GravityController(GravityConfig initialConfig, ArcLogger logger) {
        this.config = initialConfig;
        this.logger = logger;
    }

    public void setNormalState(Object normalState) {
        this.normalState = normalState;
    }

    public boolean isActive() {
        return active;
    }

    public void updateConfig(GravityConfig newConfig) {
        this.config = newConfig;
        mainHandler.post(() -> {
            if (!newConfig.enabled && active) {
                finish(true);
            }
            listenShake(resumed && newConfig.enabled);
        });
    }

    public void onLauncherResume(Activity activity) {
        launcherRef = new WeakReference<>(activity);
        resumed = true;
        listenShake(config.enabled);
    }

    public void onLauncherPause() {
        resumed = false;
        listenShake(false);
        if (active) {
            finish(false);
        }
    }

    public void onLauncherNewIntent() {
        if (active && !returning) {
            finish(true);
        }
    }

    public void onTouchEvent(MotionEvent event) {
        if (returning || world == null) return;
        float x = event.getRawX();
        float y = event.getRawY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; downTimeMs = event.getEventTime();
                fingerX = x; fingerY = y;
                grabIndex = GravitySimulation.hitTest(world, views.size(), x, y);
                if (velocityTracker != null) velocityTracker.recycle();
                velocityTracker = VelocityTracker.obtain();
                velocityTracker.addMovement(event);
                if (grabIndex >= 0) {
                    PhysicsWorld.Body b = world.bodies[grabIndex];
                    float c = (float) Math.cos(-b.rot), s = (float) Math.sin(-b.rot);
                    float px = x / PPM - b.x, py = y / PPM - b.y;
                    grabLocalX = c * px - s * py;
                    grabLocalY = s * px + c * py;
                }
                wake();
            }
            case MotionEvent.ACTION_MOVE -> {
                fingerX = x; fingerY = y;
                if (velocityTracker != null) velocityTracker.addMovement(event);
                wake();
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                Context ctx = views.isEmpty() ? null : views.get(0).getContext();
                int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
                boolean isTap = event.getActionMasked() == MotionEvent.ACTION_UP
                        && Math.hypot(x - downX, y - downY) < slop
                        && event.getEventTime() - downTimeMs < 350L;
                int grabbed = grabIndex;
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                    velocityTracker.computeCurrentVelocity(1000, 8000f);
                    if (grabbed >= 0 && !isTap) {
                        PhysicsWorld.Body b = world.bodies[grabbed];
                        b.vx = velocityTracker.getXVelocity() / PPM;
                        b.vy = velocityTracker.getYVelocity() / PPM;
                    }
                    velocityTracker.recycle();
                    velocityTracker = null;
                }
                grabIndex = -1;
                if (isTap && grabbed >= 0) {
                    View target = views.get(grabbed);
                    finish(true);
                    target.postDelayed(() -> {
                        try { target.performClick(); } catch (Throwable ignored) {}
                    }, 260L);
                }
            }
        }
    }

    private final SensorEventListener shakeListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (!config.enabled) return;
            if (shakeDetector.onSample(event.values[0], event.values[1], event.values[2],
                    SystemClock.uptimeMillis(), config.shakeThreshold)) {
                onShakeTriggered();
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final SensorEventListener gravityListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            float nx = -event.values[0];
            float ny = event.values[1];
            if (GravitySimulation.shouldWakeOnGravityChange(sleepMonitor.isSleeping(), sgx, sgy, nx, ny)) {
                wake();
            }
            sgx = nx;
            sgy = ny;
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!active || returning || world == null) return;
            float dt = lastFrameNs == 0L ? DT : Math.min((frameTimeNanos - lastFrameNs) / 1e9f, 0.05f);
            lastFrameNs = frameTimeNanos;
            accum += dt;
            GravitySimulation.applyEffectiveGravity(world, sgx, sgy, config.gravityScale);

            int steps = 0;
            while (accum >= DT * 0.999f && steps < 4) {
                if (grabIndex >= 0) steerGrabbed();
                world.step(DT);
                accum -= DT;
                steps++;
            }
            if (steps == 4) accum = 0f;
            applyBodyMatrices();

            float maxMotion = GravitySimulation.maxBodyMotion(world, views.size());
            if (sleepMonitor.update(maxMotion, grabIndex >= 0)) {
                return;
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private void onShakeTriggered() {
        if (!config.enabled) return;
        if (active) {
            if (!returning) finish(true);
            return;
        }
        Activity activity = launcherRef.get();
        if (activity == null || !isOnWorkspace(activity)) return;
        startSimulation(activity);
    }

    private boolean isOnWorkspace(Activity activity) {
        try {
            Object stateMgr = XposedHelpers.callMethod(activity, "getStateManager");
            if (normalState != null && XposedHelpers.callMethod(stateMgr, "getState") != normalState) return false;
            Class<?> floatingClass = XposedHelpers.findClassIfExists("com.android.launcher3.AbstractFloatingView", activity.getClassLoader());
            return floatingClass == null || XposedHelpers.callStaticMethod(floatingClass, "getTopOpenView", activity) == null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void startSimulation(Activity activity) {
        views.clear();
        try {
            ViewGroup workspace = (ViewGroup) XposedHelpers.callMethod(activity, "getWorkspace");
            int page = (Integer) XposedHelpers.callMethod(workspace, "getCurrentPage");
            View cellLayout = workspace.getChildAt(page);
            if (cellLayout != null) collectViews((ViewGroup) XposedHelpers.callMethod(cellLayout, "getShortcutsAndWidgets"));
            Object hotseat = XposedHelpers.callMethod(activity, "getHotseat");
            if (hotseat != null) collectViews((ViewGroup) XposedHelpers.callMethod(hotseat, "getShortcutsAndWidgets"));
        } catch (Throwable t) {
            logger.w("Gravity icon collection failed", t);
            return;
        }
        int n = views.size();
        if (n == 0) return;

        View root = activity.getWindow().getDecorView();
        float sw = root.getWidth(), sh = root.getHeight();
        float bottomInset = 0f;
        WindowInsets insets = root.getRootWindowInsets();
        if (insets != null) {
            bottomInset = insets.getInsets(WindowInsets.Type.systemGestures() | WindowInsets.Type.navigationBars()).bottom;
        }

        world = new PhysicsWorld(n + 4);
        ox = new float[n]; oy = new float[n]; lx = new float[n]; ly = new float[n];
        Random rnd = new Random();
        Rect rect = new Rect();
        for (int i = 0; i < n; i++) {
            View v = views.get(i);
            resolveBounds(v, rect);
            v.getLocationOnScreen(locationBuf);
            lx[i] = rect.exactCenterX();
            ly[i] = rect.exactCenterY();
            ox[i] = locationBuf[0] + lx[i];
            oy[i] = locationBuf[1] + ly[i];
            float w = rect.width() / PPM, h = rect.height() / PPM;
            PhysicsWorld.Body b = world.bodies[i];
            b.set(w, h, w * h * 10f);
            b.x = ox[i] / PPM;
            b.y = oy[i] / PPM;
            float side = (ox[i] - sw / 2f) / Math.max(1f, sw);
            float spin = 1f / (float) Math.sqrt(Math.max(0.3f, w * h * 10f));
            b.vx = side * 1.6f + (rnd.nextFloat() - 0.5f) * 1.4f;
            b.vy = -0.8f - rnd.nextFloat() * 1.6f;
            b.w = (rnd.nextBoolean() ? 1 : -1) * (2f + rnd.nextFloat() * 4f) * spin;
        }
        float worldW = sw / PPM, worldH = (sh - bottomInset) / PPM, wallT = 1f;
        configureWall(world.bodies[n], worldW / 2f, worldH + wallT / 2f, worldW + 2f * wallT, wallT);
        configureWall(world.bodies[n + 1], worldW / 2f, -wallT / 2f - 0.6f, worldW + 2f * wallT, wallT);
        configureWall(world.bodies[n + 2], -wallT / 2f, worldH / 2f, wallT, worldH + 2f * wallT);
        configureWall(world.bodies[n + 3], worldW + wallT / 2f, worldH / 2f, wallT, worldH + 2f * wallT);

        unclipParents();
        sgx = 0f; sgy = 9.8f;
        listenGravity(true);
        active = true; returning = false;
        sleepMonitor.reset();
        accum = 0f; lastFrameNs = 0L;
        Choreographer.getInstance().postFrameCallback(frameCallback);
        root.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
    }

    private static void configureWall(PhysicsWorld.Body b, float x, float y, float w, float h) {
        b.set(w, h, 0f);
        b.x = x; b.y = y; b.friction = 0.6f;
    }

    private void collectViews(ViewGroup group) {
        if (group == null) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            View v = group.getChildAt(i);
            if (v.getVisibility() == View.VISIBLE && v.getWidth() > 0 && v.isAttachedToWindow()) views.add(v);
        }
    }

    private static void resolveBounds(View v, Rect r) {
        try {
            if (v.getClass().getName().contains("FolderIcon")) {
                XposedHelpers.callMethod(v, "getPreviewBounds", r);
            } else {
                XposedHelpers.callMethod(v, "getIconBounds", (Integer) XposedHelpers.callMethod(v, "getIconSize"), r);
            }
            if (!r.isEmpty()) return;
        } catch (Throwable ignored) {}
        r.set(v.getPaddingLeft(), v.getPaddingTop(), v.getWidth() - v.getPaddingRight(), v.getHeight() - v.getPaddingBottom());
        if (r.width() <= 0 || r.height() <= 0) r.set(0, 0, v.getWidth(), v.getHeight());
    }

    private void unclipParents() {
        unclipped.clear();
        clipWas.clear();
        for (View v : views) {
            for (ViewParent p = v.getParent(); p instanceof ViewGroup g; p = p.getParent()) {
                if (unclipped.contains(g)) continue;
                unclipped.add(g);
                clipWas.add(new boolean[]{g.getClipChildren(), g.getClipToPadding()});
                g.setClipChildren(false);
                g.setClipToPadding(false);
            }
        }
    }

    private void reclipParents() {
        for (int i = 0; i < unclipped.size(); i++) {
            unclipped.get(i).setClipChildren(clipWas.get(i)[0]);
            unclipped.get(i).setClipToPadding(clipWas.get(i)[1]);
        }
        unclipped.clear();
        clipWas.clear();
    }

    private void wake() {
        if (!active || returning || !sleepMonitor.isSleeping()) return;
        sleepMonitor.wake();
        lastFrameNs = 0L;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    private void applyBodyMatrices() {
        for (int i = 0; i < views.size(); i++) {
            PhysicsWorld.Body b = world.bodies[i];
            setViewTransform(views.get(i), i, b.x * PPM - ox[i], b.y * PPM - oy[i], b.rot);
        }
    }

    private void setViewTransform(View v, int index, float dx, float dy, float rot) {
        if (Math.abs(dx) < 0.3f && Math.abs(dy) < 0.3f && Math.abs(rot) < 0.0005f) {
            v.setAnimationMatrix(null);
            return;
        }
        matrix.reset();
        matrix.postRotate((float) Math.toDegrees(rot), lx[index], ly[index]);
        matrix.postTranslate(dx, dy);
        v.setAnimationMatrix(matrix);
    }

    private void steerGrabbed() {
        PhysicsWorld.Body b = world.bodies[grabIndex];
        float c = (float) Math.cos(b.rot), s = (float) Math.sin(b.rot);
        float gx = b.x + c * grabLocalX - s * grabLocalY;
        float gy = b.y + s * grabLocalX + c * grabLocalY;
        b.vx = (fingerX / PPM - gx) * 18f;
        b.vy = (fingerY / PPM - gy) * 18f;
        b.w *= 0.9f;
    }

    private void finish(boolean animate) {
        if (!active) return;
        listenGravity(false);
        grabIndex = -1;
        if (returnAnimator != null) {
            ValueAnimator prev = returnAnimator;
            returnAnimator = null;
            prev.cancel();
        }
        int n = views.size();
        if (!animate || world == null) {
            for (View v : views) v.setAnimationMatrix(null);
            cleanup();
            return;
        }
        returning = true;
        float[] dx = new float[n], dy = new float[n], rot = new float[n];
        for (int i = 0; i < n; i++) {
            PhysicsWorld.Body b = world.bodies[i];
            dx[i] = b.x * PPM - ox[i];
            dy[i] = b.y * PPM - oy[i];
            rot[i] = GravitySimulation.shortestAngleRadians(b.rot);
        }
        long duration = GravitySimulation.springReturnDurationMs();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(duration + 14L * Math.max(0, n - 1));
        va.addUpdateListener(anim -> {
            long t = anim.getCurrentPlayTime();
            for (int i = 0; i < n; i++) {
                float k = GravitySimulation.springReturnFactor(Math.max(0L, t - 14L * i), duration);
                setViewTransform(views.get(i), i, dx[i] * k, dy[i] * k, rot[i] * k);
            }
        });
        va.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (returnAnimator != va) return;
                returnAnimator = null;
                for (View v : views) v.setAnimationMatrix(null);
                cleanup();
            }
        });
        returnAnimator = va;
        va.start();
    }

    private void cleanup() {
        active = false;
        returning = false;
        sleepMonitor.reset();
        reclipParents();
        views.clear();
        world = null;
    }

    private boolean ensureSensors(Context context) {
        if (sensorManager == null) {
            sensorManager = context.getSystemService(SensorManager.class);
            if (sensorManager == null) return false;
            accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
        }
        return accelSensor != null;
    }

    private void listenShake(boolean want) {
        Activity activity = launcherRef.get();
        if (activity == null || !ensureSensors(activity)) return;
        if (want && !shakeRegistered) {
            shakeDetector.reset();
            shakeRegistered = sensorManager.registerListener(shakeListener, accelSensor, SensorManager.SENSOR_DELAY_GAME);
        } else if (!want && shakeRegistered) {
            sensorManager.unregisterListener(shakeListener);
            shakeRegistered = false;
        }
    }

    private void listenGravity(boolean want) {
        if (sensorManager == null || gravitySensor == null) return;
        if (want && !gravityRegistered) {
            gravityRegistered = sensorManager.registerListener(gravityListener, gravitySensor, SensorManager.SENSOR_DELAY_GAME);
        } else if (!want && gravityRegistered) {
            sensorManager.unregisterListener(gravityListener);
            gravityRegistered = false;
        }
    }
}
