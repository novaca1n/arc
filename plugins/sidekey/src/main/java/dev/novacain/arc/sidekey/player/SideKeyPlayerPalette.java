package dev.novacain.arc.sidekey.player;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * Extracts a heavily muted tint from album art to sit underneath the dense #0B0B0D surface.
 * Returns {@code 0} when no artwork is present so the card renders as pure #0B0B0D.
 */
final class SideKeyPlayerPalette {
    private SideKeyPlayerPalette() {}

    static int tint(Bitmap artwork) {
        if (artwork == null || artwork.isRecycled()) return 0;
        try {
            int w = artwork.getWidth();
            int h = artwork.getHeight();
            if (w <= 0 || h <= 0) return 0;
            float[] hsv = new float[3];
            float red = 0f, green = 0f, blue = 0f, weight = 0f;
            for (int row = 1; row <= 4; row++) {
                for (int col = 1; col <= 4; col++) {
                    int color = artwork.getPixel(col * w / 5, row * h / 5);
                    Color.colorToHSV(color, hsv);
                    float sample = (0.25f + 0.75f * hsv[1]) * hsv[2] * (Color.alpha(color) / 255f);
                    red += sample * Color.red(color);
                    green += sample * Color.green(color);
                    blue += sample * Color.blue(color);
                    weight += sample;
                }
            }
            if (weight < 0.2f) return 0;
            Color.RGBToHSV(Math.round(red / weight), Math.round(green / weight), Math.round(blue / weight), hsv);
            hsv[1] = Math.min(0.38f, hsv[1]);
            hsv[2] = Math.min(0.75f, hsv[2]);
            return Color.HSVToColor(hsv);
        } catch (RuntimeException ignored) {
            return 0;
        }
    }
}
