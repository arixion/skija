package dev.skui.render;

import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontMgr;
import io.github.humbleui.skija.FontStyle;
import io.github.humbleui.skija.Typeface;

/** System font lookup with sensible UI defaults. Paragraph-based text layout comes in phase 4. */
public final class Fonts {

    private static final String[] UI_FAMILIES = {"Inter", "Cantarell", "Noto Sans", "DejaVu Sans", "Segoe UI", "SF Pro Text"};
    /** Compact default UI text size (logical px). */
    public static final float DEFAULT_SIZE = 13f;
    private static volatile Typeface uiTypeface;

    private Fonts() {}

    public static Typeface uiTypeface() {
        Typeface tf = uiTypeface;
        if (tf == null) {
            tf = FontMgr.getDefault().matchFamiliesStyle(UI_FAMILIES, FontStyle.NORMAL);
            if (tf == null) tf = FontMgr.getDefault().matchFamilyStyle(null, FontStyle.NORMAL);
            uiTypeface = tf;
        }
        return tf;
    }

    /** UI font at a size and weight/slant, e.g. {@code Fonts.ui(14, FontStyle.BOLD)} for titles. */
    public static Font ui(float size, FontStyle style) {
        Typeface tf = STYLED.computeIfAbsent(style, s -> {
            Typeface t = FontMgr.getDefault().matchFamiliesStyle(UI_FAMILIES, s);
            return t != null ? t : uiTypeface();
        });
        return new Font(tf, size).setSubpixel(true);
    }

    private static final java.util.Map<FontStyle, Typeface> STYLED = new java.util.concurrent.ConcurrentHashMap<>();

    public static Font defaultFont() {
        return new Font(uiTypeface(), DEFAULT_SIZE).setSubpixel(true);
    }
}
