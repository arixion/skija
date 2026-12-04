package dev.skui.core.theme;

/** ARGB colour arithmetic. */
public final class Colors {
    private Colors() {}

    public static int alpha(int argb) { return argb >>> 24; }

    public static int withAlpha(int argb, int alpha) { return (alpha << 24) | (argb & 0xFFFFFF); }

    /** Linear blend from {@code a} (t=0) to {@code b} (t=1), including alpha. */
    public static int mix(int a, int b, float t) {
        int r = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int ca = (a >>> shift) & 0xFF, cb = (b >>> shift) & 0xFF;
            r |= (Math.round(ca + (cb - ca) * t) & 0xFF) << shift;
        }
        return r;
    }

    /** WCAG relative luminance (0 black … 1 white). */
    public static double luminance(int argb) {
        double r = channel((argb >> 16) & 0xFF), g = channel((argb >> 8) & 0xFF), b = channel(argb & 0xFF);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double channel(int c) {
        double s = c / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    /** Black or white, whichever reads better on {@code background}. */
    public static int readableOn(int background) {
        return luminance(background) > 0.45 ? 0xFF1E1E22 : 0xFFFFFFFF;
    }

    /** HSB (all 0..1) to opaque RGB 0xFFRRGGBB. */
    public static int hsbToRgb(float h, float s, float b) {
        float r, g, bl;
        if (s == 0) { r = g = bl = b; }
        else {
            float hh = (h - (float) Math.floor(h)) * 6f;
            int i = (int) Math.floor(hh);
            float f = hh - i, p = b * (1 - s), q = b * (1 - s * f), t = b * (1 - s * (1 - f));
            switch (i) {
                case 0 -> { r = b; g = t; bl = p; }
                case 1 -> { r = q; g = b; bl = p; }
                case 2 -> { r = p; g = b; bl = t; }
                case 3 -> { r = p; g = q; bl = b; }
                case 4 -> { r = t; g = p; bl = b; }
                default -> { r = b; g = p; bl = q; }
            }
        }
        return 0xFF000000 | Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(bl * 255);
    }

    /** RGB to {hue, saturation, brightness}, each 0..1. */
    public static float[] rgbToHsb(int argb) {
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float bri = max / 255f, sat = max == 0 ? 0 : (max - min) / (float) max, hue = 0;
        if (sat != 0) {
            float d = max - min;
            float rc = (max - r) / d, gc = (max - g) / d, bc = (max - b) / d;
            if (r == max) hue = bc - gc; else if (g == max) hue = 2 + rc - bc; else hue = 4 + gc - rc;
            hue /= 6;
            if (hue < 0) hue += 1;
        }
        return new float[]{hue, sat, bri};
    }
}
