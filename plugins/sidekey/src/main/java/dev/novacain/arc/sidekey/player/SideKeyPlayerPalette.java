package dev.novacain.arc.sidekey.player;

import android.graphics.Bitmap;
import android.graphics.Color;

final class SideKeyPlayerPalette {
    private SideKeyPlayerPalette() {}

    static int tint(Bitmap artwork, int fallback) {
        if (artwork == null || artwork.isRecycled()) return fallback;
        try {
            float[] hsv = new float[3];
            float red = 0f, green = 0f, blue = 0f, weight = 0f;
            for (int row = 1; row <= 4; row++) {
                for (int col = 1; col <= 4; col++) {
                    int color = artwork.getPixel(col * artwork.getWidth() / 5, row * artwork.getHeight() / 5);
                    Color.colorToHSV(color, hsv);
                    float sample = hsv[1] * hsv[2] * Color.alpha(color) / 255f;
                    red += sample * Color.red(color);
                    green += sample * Color.green(color);
                    blue += sample * Color.blue(color);
                    weight += sample;
                }
            }
            if (weight < .3f) return fallback;
            Color.RGBToHSV(Math.round(red / weight), Math.round(green / weight), Math.round(blue / weight), hsv);
            hsv[1] = Math.min(.58f, hsv[1]);
            hsv[2] = .94f;
            return Color.HSVToColor(hsv);
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }
}
