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
}
