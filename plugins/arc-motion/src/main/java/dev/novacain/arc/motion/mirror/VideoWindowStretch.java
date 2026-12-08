package dev.novacain.arc.motion.mirror;

import android.graphics.Rect;
import android.view.SurfaceControl;

import com.novacain.arc.sdk.ArcLogger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Applies {@code SurfaceControl.Transaction.setStretchEffect} in Launcher's native transaction
 * using pre-cached {@link Field} and {@link Method} handles (zero reflection lookup per frame).
 */
public final class VideoWindowStretch {
    private final Field surfaceField;
    private final Field ownerField;
    private final Field transactionField;
    private final Method stretchMethod;
    private final ArcLogger logger;
    private final WeakHashMap<SurfaceControl, Boolean> active = new WeakHashMap<>();
    private boolean loggedFailure;

    private VideoWindowStretch(
            Field surfaceField,
            Field ownerField,
            Field transactionField,
            Method stretchMethod,
            ArcLogger logger
    ) {
        this.surfaceField = surfaceField;
        this.ownerField = ownerField;
        this.transactionField = transactionField;
        this.stretchMethod = stretchMethod;
        this.logger = logger;
    }

    public static VideoWindowStretch find(Class<?> propertiesClass, MotionSymbols symbols, ArcLogger logger) {
        if (propertiesClass == null) return null;
        try {
            Class<?> owner = propertiesClass.getEnclosingClass();
            if (owner == null) return null;
            Field surface = MotionSymbols.findFieldOfType(propertiesClass, SurfaceControl.class);
            Field parent = MotionSymbols.findFieldOfType(propertiesClass, owner);
            Field transaction = MotionSymbols.findFieldOfType(owner, SurfaceControl.Transaction.class);
            Method effect = symbols != null ? symbols.setStretchEffectMethod() : null;
            if (effect == null) {
                effect = MotionSymbols.findStretchMethodFallback();
            }
            if (surface == null || parent == null || transaction == null || effect == null) {
                if (logger != null) logger.w("arc-motion: native window stretch unavailable", null);
                return null;
            }
            return new VideoWindowStretch(surface, parent, transaction, effect, logger);
        } catch (Throwable failure) {
            if (logger != null) logger.w("arc-motion: native window stretch unavailable", failure);
            return null;
        }
    }

    public synchronized void apply(Object properties, Rect crop, float x, float y) {
        update(properties, crop, x, y);
    }

    public synchronized void clear(Object properties) {
        update(properties, null, 0f, 0f);
    }

    public SurfaceControl surface(Object properties) {
        try {
            return (SurfaceControl) surfaceField.get(properties);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public SurfaceControl.Transaction transaction(Object properties) {
        try {
            return (SurfaceControl.Transaction) transactionField.get(ownerField.get(properties));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void update(Object properties, Rect crop, float x, float y) {
        try {
            SurfaceControl surface = (SurfaceControl) surfaceField.get(properties);
            if (surface == null || !surface.isValid()) return;
            SurfaceControl.Transaction transaction =
                    (SurfaceControl.Transaction) transactionField.get(ownerField.get(properties));
            if (crop != null && (Math.abs(x) > 0.001f || Math.abs(y) > 0.001f)) {
                float w = crop.width();
                float h = crop.height();
                stretchMethod.invoke(transaction, surface, w, h, x, y, 0.25f, 0.30f, 0f, 0f, w, h);
                active.put(surface, Boolean.TRUE);
            } else if (active.containsKey(surface)) {
                stretchMethod.invoke(transaction, surface, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f);
                active.remove(surface);
            }
        } catch (Throwable failure) {
            if (!loggedFailure) {
                loggedFailure = true;
                if (logger != null) logger.w("arc-motion: native window stretch frame failed", failure);
            }
        }
    }
}
