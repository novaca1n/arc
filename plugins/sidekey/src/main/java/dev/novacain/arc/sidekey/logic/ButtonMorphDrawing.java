package dev.novacain.arc.sidekey.logic;

import android.graphics.Matrix;
import android.graphics.Path;

/**
 * Builds the continuous docked outline path from the physical housing edge inward.
 */
public final class ButtonMorphDrawing {
    public final Path path = new Path();
    private final Matrix transform = new Matrix();

    public void update(int edge, ButtonMorph.Frame frame) {
        boolean side = (edge & 1) == 0;
        float depth = side ? frame.width : frame.height;
        float half = (side ? frame.height : frame.width) / 2f;
        float radius = frame.radius;
        float mouth = frame.mouth;
        float shoulder = Math.min(depth - radius, (half - mouth) * 2.2f);

        path.reset();
        path.moveTo(0f, -mouth);
        path.cubicTo(shoulder * 0.35f, -mouth, shoulder * 0.52f, -half, shoulder, -half);
        path.lineTo(depth - radius, -half);
        path.quadTo(depth, -half, depth, -half + radius);
        path.lineTo(depth, half - radius);
        path.quadTo(depth, half, depth - radius, half);
        path.lineTo(shoulder, half);
        path.cubicTo(shoulder * 0.52f, half, shoulder * 0.35f, mouth, 0f, mouth);
        path.close();

        float x = frame.left + (side ? (edge == 0 ? frame.width : 0f) : frame.width / 2f);
        float y = frame.top + (side ? frame.height / 2f : (edge == 1 ? frame.height : 0f));
        transform.setRotate(180f + edge * 90f);
        transform.postTranslate(x, y);
        path.transform(transform);
    }
}
