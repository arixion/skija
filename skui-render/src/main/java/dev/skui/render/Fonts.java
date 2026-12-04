package dev.skui.render;

import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontMgr;
import io.github.humbleui.skija.FontStyle;
import io.github.humbleui.skija.Typeface;

/** System font lookup with sensible UI defaults. Paragraph-based text layout comes in phase 4. */
public final class Fonts {

    private static final String[] UI_FAMILIES = {"Inter", "Cantarell", "Noto Sans", "DejaVu Sans", "Segoe UI", "SF Pro Text"};
    /** Compact default UI text size (logical px). */
    public static final float DEFAULT_SIZE = 14f;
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

    /**
     * UI font at a size and weight/slant, e.g. {@code Fonts.ui(14, FontStyle.BOLD)} for titles. Instances are
     * cached and shared: treat them as immutable (don't change their size or close them).
     */
    public static Font ui(float size, FontStyle style) {
        return FONTS.computeIfAbsent(style.hashCode() * 31L + Float.floatToIntBits(size), k -> {
            Typeface tf = STYLED.computeIfAbsent(style, s -> {
                Typeface t = FontMgr.getDefault().matchFamiliesStyle(UI_FAMILIES, s);
                return t != null ? t : uiTypeface();
            });
            return new Font(tf, size).setSubpixel(true);
        });
    }

    /** Monospaced font for code and terminals. */
    public static Font mono(float size) {
        return FONTS.computeIfAbsent(-1_000_000L - Float.floatToIntBits(size), k -> {
            Typeface t = FontMgr.getDefault().matchFamiliesStyle(new String[]{"JetBrains Mono", "Source Code Pro", "Noto Sans Mono", "DejaVu Sans Mono", "Liberation Mono", "monospace"}, FontStyle.NORMAL);
            return new Font(t != null ? t : uiTypeface(), size).setSubpixel(true);
        });
    }

    private static final java.util.Map<Long, Font> FONTS = new java.util.concurrent.ConcurrentHashMap<>();

    private static final java.util.Map<FontStyle, Typeface> STYLED = new java.util.concurrent.ConcurrentHashMap<>();

    private static volatile io.github.humbleui.skija.paragraph.FontCollection collection;

    /** The system fonts (with fallback, e.g. for emoji) for rich-text paragraphs. Shared; don't close it. */
    public static io.github.humbleui.skija.paragraph.FontCollection collection() {
        var c = collection;
        if (c == null) {
            synchronized (Fonts.class) {
                if (collection == null) collection = new io.github.humbleui.skija.paragraph.FontCollection().setDefaultFontManager(FontMgr.getDefault());
                c = collection;
            }
        }
        return c;
    }

    private static volatile String[] monoEmoji;

    /**
     * Families of installed one-colour emoji fonts ("Noto Emoji", "Symbola"), to list after the text font in a
     * paragraph so emoji are drawn as outlines in the text colour rather than as colour pictures. Empty if none.
     */
    public static String[] monochromeEmojiFamilies() {
        var m = monoEmoji;
        if (m == null) {
            var fm = FontMgr.getDefault();
            m = java.util.stream.Stream.of("Noto Emoji", "Symbola").filter(f -> {
                try (var set = fm.matchFamily(f)) { return set.count() > 0; }
            }).toArray(String[]::new);
            monoEmoji = m;
        }
        return m;
    }

    public static Font defaultFont() {
        return ui(DEFAULT_SIZE, FontStyle.NORMAL);
    }
}
