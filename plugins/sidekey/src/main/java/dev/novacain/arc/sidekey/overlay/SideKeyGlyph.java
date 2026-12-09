package dev.novacain.arc.sidekey.overlay;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

final class SideKeyGlyph {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    void draw(Canvas c, String key, float x, float y, float side, int tint, float opacity) {
        if (opacity <= .01f) return;
        c.save();
        c.translate(x, y);
        c.scale(side / 10f, side / 10f);
        paint.setColor(tint);
        paint.setAlpha(Math.round(255f * opacity));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        switch (key) {
            case "camera" -> {
                c.drawRoundRect(-9, -6, 9, 7, 2, 2, paint);
                c.drawCircle(0, .5f, 3.4f, paint);
                line(c, -4,-6,-2,-9,3,-9,5,-6);
            }
            case "torch", "torch_on", "torch_off" -> {
                line(c, -7,-8,7,-8,4,-3,3,0,3,9,-3,9,-3,0,-4,-3,-7,-8);
                line(c, -4,-3,4,-3);
            }
            case "screenshot" -> {
                line(c,-9,-3,-9,-9,-3,-9);
                line(c,3,-9,9,-9,9,-3);
                line(c,9,3,9,9,3,9);
                line(c,-3,9,-9,9,-9,3);
                c.drawCircle(0,0,2.4f,paint);
            }
            case "media_pause" -> {
                line(c,-4,-7,-4,7);
                line(c,3,-7,3,7);
            }
            case "media", "media_play" -> {
                line(c,-6,-8,5,0,-6,8,-6,-8);
                line(c,8,-3,8,3);
            }
            case "ringer_vibrate" -> {
                c.drawRoundRect(-4,-8,4,8,2,2,paint);
                line(c,-7,-6,-10,0,-7,6);
                line(c,7,-6,10,0,7,6);
            }
            case "ringer_sound", "ringer_silent" -> {
                line(c,-9,-3,-5,-3,0,-8,0,8,-5,3,-9,3,-9,-3);
                if ("ringer_sound".equals(key)) {
                    c.drawArc(-6,-8,9,8,-52,104,false,paint);
                } else {
                    line(c,4,-3,9,3);
                    line(c,9,-3,4,3);
                }
            }
            case "error" -> {
                c.drawCircle(0,0,9,paint);
                line(c,0,-4,0,1);
                c.drawCircle(0,5,.65f,paint);
            }
            default -> line(c,-8,0,-2,6,8,-6);
        }
        c.restore();
    }

    private void line(Canvas canvas, float... xy) {
        path.reset();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        canvas.drawPath(path, paint);
    }
}
