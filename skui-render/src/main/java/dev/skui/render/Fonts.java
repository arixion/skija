package dev.skui.render;

import io.github.humbleui.skija.Data;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontMgr;
import io.github.humbleui.skija.FontStyle;
import io.github.humbleui.skija.FontStyleSet;
import io.github.humbleui.skija.Typeface;
import io.github.humbleui.skija.paragraph.FontCollection;
import io.github.humbleui.skija.paragraph.TypefaceFontProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * The fonts text is drawn with. By default they are looked up among the system's fonts, with sensible UI defaults;
 * an app that ships its own fonts calls {@link #useOnly} first, and then no system font is ever looked at.
 */
public final class Fonts {

    private static final String[] UI_FAMILIES = {"Inter", "Cantarell", "Noto Sans", "DejaVu Sans", "Segoe UI", "SF Pro Text"};
    private static final String[] MONO_FAMILIES = {"JetBrains Mono", "Source Code Pro", "Noto Sans Mono", "DejaVu Sans Mono", "Liberation Mono", "monospace"};
    /** Compact default UI text size (logical px). */
    public static final float DEFAULT_SIZE = 14f;
    private static volatile Typeface uiTypeface;

    /** The app's own fonts, when {@link #useOnly} was called; null to use the system's. */
    private static volatile TypefaceFontProvider bundled;
    private static String bundledUi, bundledMono;
    private static String[] bundledFallbacks = new String[0];
    /** The font files' bytes, kept alive as long as their typefaces. */
    private static final List<Data> bundledData = new ArrayList<>();

    private Fonts() {}

    /**
     * Uses only these font files, never the system's: {@code ui} and {@code mono} are family names in them, and
     * {@code fallbacks} (also in them) are tried in order for characters the text font lacks, such as symbols and
     * emoji. Call once, before any text is measured or drawn.
     *
     * @param files the contents of .ttf/.otf files
     */
    public static synchronized void useOnly(List<byte[]> files, String ui, String mono, List<String> fallbacks) {
        TypefaceFontProvider provider = new TypefaceFontProvider();
        FontMgr parser = FontMgr.getDefault(); // only reads the files' bytes; it is never asked to find a font
        for (byte[] f : files) {
            Data d = Data.makeFromBytes(f);
            Typeface tf = parser.makeFromData(d);
            if (tf == null) throw new IllegalArgumentException("Not a font file (" + f.length + " bytes)");
            bundledData.add(d);
            provider.registerTypeface(tf);
        }
        if (provider.matchFamilyStyle(ui, FontStyle.NORMAL) == null) throw new IllegalArgumentException("No font for the family " + ui);
        if (provider.matchFamilyStyle(mono, FontStyle.NORMAL) == null) throw new IllegalArgumentException("No font for the family " + mono);
        bundledUi = ui;
        bundledMono = mono;
        bundledFallbacks = fallbacks.toArray(String[]::new);
        bundled = provider;
        uiTypeface = null;
        FONTS.clear();
        STYLED.clear();
        collection = null;
        monoEmoji = null;
    }

    /** True once {@link #useOnly} has given the app's own fonts. */
    public static boolean isBundled() { return bundled != null; }

    public static Typeface uiTypeface() {
        Typeface tf = uiTypeface;
        if (tf == null) {
            TypefaceFontProvider b = bundled;
            if (b != null) {
                tf = b.matchFamilyStyle(bundledUi, FontStyle.NORMAL);
            } else {
                tf = FontMgr.getDefault().matchFamiliesStyle(UI_FAMILIES, FontStyle.NORMAL);
                if (tf == null) tf = FontMgr.getDefault().matchFamilyStyle(null, FontStyle.NORMAL);
            }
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
                TypefaceFontProvider b = bundled;
                Typeface t = b != null ? b.matchFamilyStyle(bundledUi, s) : FontMgr.getDefault().matchFamiliesStyle(UI_FAMILIES, s);
                return t != null ? t : uiTypeface();
            });
            return new Font(tf, size).setSubpixel(true);
        });
    }

    /** Monospaced font for code and terminals. */
    public static Font mono(float size) {
        return FONTS.computeIfAbsent(-1_000_000L - Float.floatToIntBits(size), k -> {
            TypefaceFontProvider b = bundled;
            Typeface t = b != null ? b.matchFamilyStyle(bundledMono, FontStyle.NORMAL) : FontMgr.getDefault().matchFamiliesStyle(MONO_FAMILIES, FontStyle.NORMAL);
            return new Font(t != null ? t : uiTypeface(), size).setSubpixel(true);
        });
    }

    private static final Map<Long, Font> FONTS = new ConcurrentHashMap<>();

    private static final Map<FontStyle, Typeface> STYLED = new ConcurrentHashMap<>();

    private static volatile FontCollection collection;

    /**
     * The fonts for rich-text paragraphs. Shared; don't close it. With {@link #useOnly} it holds only the app's fonts
     * and never falls back to the system's; list {@link #fallbackFamilies()} after the text font instead.
     */
    public static FontCollection collection() {
        FontCollection c = collection;
        if (c == null) {
            synchronized (Fonts.class) {
                if (collection == null) {
                    TypefaceFontProvider b = bundled;
                    collection = b != null
                            ? new FontCollection().setAssetFontManager(b).setEnableFallback(false) // families are found among the app's fonts only
                            : new FontCollection().setDefaultFontManager(FontMgr.getDefault());
                }
                c = collection;
            }
        }
        return c;
    }

    /**
     * Families to list after the text font in a paragraph, for characters it lacks: the app's fallbacks given to
     * {@link #useOnly}, or else the installed one-colour emoji fonts (so emoji are outlines in the text colour).
     */
    public static String[] fallbackFamilies() {
        return bundled != null ? bundledFallbacks.clone() : monochromeEmojiFamilies();
    }

    private static volatile String[] monoEmoji;

    /**
     * Families of installed one-colour emoji fonts ("Noto Emoji", "Symbola"), to list after the text font in a
     * paragraph so emoji are drawn as outlines in the text colour rather than as colour pictures. Empty if none.
     * With {@link #useOnly}, the app's fallbacks instead (the system is not asked).
     */
    public static String[] monochromeEmojiFamilies() {
        if (bundled != null) return bundledFallbacks.clone();
        String[] m = monoEmoji;
        if (m == null) {
            FontMgr fm = FontMgr.getDefault();
            m = Stream.of("Noto Emoji", "Symbola").filter(f -> {
                try (FontStyleSet set = fm.matchFamily(f)) { return set.count() > 0; }
            }).toArray(String[]::new);
            monoEmoji = m;
        }
        return m;
    }

    public static Font defaultFont() {
        return ui(DEFAULT_SIZE, FontStyle.NORMAL);
    }
}
