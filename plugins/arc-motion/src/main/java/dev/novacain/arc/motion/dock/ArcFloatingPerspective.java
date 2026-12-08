package dev.novacain.arc.motion.dock;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.os.Looper;
import android.view.View;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import dev.novacain.arc.motion.pipeline.MotionFramePipeline;
import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * AGSL {@link RuntimeShader} perspective projection applied to Launcher's
 * {@code FloatingIconView} and {@code FloatingWidgetView} during transitions.
 */
public final class ArcFloatingPerspective {
    private static final String STATE = "dev.novacain.arc.motion.floatingPerspective";
    private static final String SHADER = """
            uniform shader content;
            uniform float2 size;
            uniform float taper;
            uniform float skew;
            uniform float bow;
            half4 main(float2 point) {
                float2 uv = point / size;
                float span = mix(1.0 + taper, 1.0 - taper, uv.y);
                float shift = skew * (0.5 - uv.y) + 4.0 * bow * uv.y * (1.0 - uv.y);
                float padding = abs(taper) + abs(skew) + 2.0 * abs(bow);
                float x = 0.5 + ((uv.x - 0.5) * (1.0 + padding) - shift) / span;
                float y = uv.y * (1.0 - taper) / span;
                if (x < 0.0 || x > 1.0 || y < 0.0 || y > 1.0) return half4(0.0);
                return content.eval(float2(x, y) * size);
            }
            """;

    private final MotionFramePipeline pipeline;
    private final MotionSymbols symbols;
    private final ArcLogger logger;

    public ArcFloatingPerspective(MotionFramePipeline pipeline, MotionSymbols symbols, ArcLogger logger) {
        this.pipeline = pipeline;
        this.symbols = symbols;
        this.logger = logger;
    }

    public void install(ClassLoader loader) {
        hookView(symbols.resolveClass(MotionSymbols.FLOATING_ICON_VIEW, loader));
        hookView(symbols.resolveClass(MotionSymbols.FLOATING_WIDGET_VIEW, loader));
    }

    private void hookView(Class<?> type) {
        if (type == null) return;
        XposedBridge.hookAllMethods(type, "update", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (p.hasThrowable() || Looper.myLooper() != Looper.getMainLooper()
                        || !(p.thisObject instanceof View view)) return;
                MotionFramePipeline.FloatingShape shape = pipeline.currentFloatingShape();
                try {
                    apply(view, shape);
                } catch (RuntimeException failure) {
                    if (logger != null) logger.w("arc-motion: floating perspective unavailable", failure);
                }
            }
        });
        XposedBridge.hookAllMethods(type, "onAnimationEnd", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (Looper.myLooper() == Looper.getMainLooper() && p.thisObject instanceof View view
                        && XposedHelpers.getAdditionalInstanceField(view, STATE) instanceof Projection projection) {
                    projection.clear(view);
                }
            }
        });
    }

    private static void apply(View view, MotionFramePipeline.FloatingShape shape) {
        Object state = XposedHelpers.getAdditionalInstanceField(view, STATE);
        if (shape == null || Math.abs(shape.taper) + Math.abs(shape.skew) + Math.abs(shape.bow) < 0.008f
                || !view.isAttachedToWindow() || !view.isHardwareAccelerated()
                || view.getWidth() <= 0 || view.getHeight() <= 0) {
            if (state instanceof Projection projection) projection.clear(view);
            return;
        }
        Projection projection;
        if (state instanceof Projection previous) {
            projection = previous;
        } else {
            projection = new Projection();
            XposedHelpers.setAdditionalInstanceField(view, STATE, projection);
            view.addOnAttachStateChangeListener(projection);
        }
        projection.draw(view, shape);
    }

    private static final class Projection implements View.OnAttachStateChangeListener {
        private final RuntimeShader shader = new RuntimeShader(SHADER);
        private int width;
        private int height;
        private float taper;
        private float skew;
        private float bow;

        void draw(View view, MotionFramePipeline.FloatingShape next) {
            int w = view.getWidth();
            int h = view.getHeight();
            if (width == w && height == h && taper == next.taper && skew == next.skew && bow == next.bow) return;
            shader.setFloatUniform("size", w, h);
            shader.setFloatUniform("taper", next.taper);
            shader.setFloatUniform("skew", next.skew);
            shader.setFloatUniform("bow", next.bow);
            view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"));
            width = w;
            height = h;
            taper = next.taper;
            skew = next.skew;
            bow = next.bow;
        }

        void clear(View view) {
            view.setRenderEffect(null);
            view.removeOnAttachStateChangeListener(this);
            XposedHelpers.removeAdditionalInstanceField(view, STATE);
        }

        @Override public void onViewAttachedToWindow(View view) {}
        @Override public void onViewDetachedFromWindow(View view) { clear(view); }
    }
}
