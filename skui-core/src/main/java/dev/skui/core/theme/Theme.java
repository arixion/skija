package dev.skui.core.theme;

import dev.skui.platform.Appearance;

import java.lang.reflect.RecordComponent;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Colour tokens for the compact Skui look. The title bar deliberately has no token of its own: it is
 * always painted with {@link #windowBackground}, so frame and content read as one surface.
 *
 * <p>{@link #fromAppearance} follows the system preference; set the {@code skui.colorScheme} system
 * property to {@code light} or {@code dark} to force one.
 */
public record Theme(
        boolean isDark,
        int windowBackground,
        int text,
        int secondaryText,
        int disabledText,
        int accent,
        int accentHover,
        int accentPressed,
        int onAccent,
        int link,
        // controls
        int controlBackground,
        int controlHover,
        int controlPressed,
        int controlBorder,
        int inputBackground,
        int inputBorder,
        int focusRing,
        int trackBackground,
        // selection
        int selection,
        int selectionText,
        int selectionInactive,
        int textSelection,
        int hoverRow,
        // surfaces
        int surface,
        int popupBackground,
        int popupBorder,
        int separator,
        int headerBackground,
        int gridLine,
        int scrollThumb,
        int scrollThumbHover,
        int tooltipBackground,
        int tooltipText,
        int danger,
        int success,
        int warning,
        // highlight for a component that something is dragged over and that will take the drop
        int dropTarget,
        // window frame
        int titleText,
        int titleTextInactive,
        int titleButton,
        int titleButtonHover,
        int titleButtonPressed,
        int titleIcon,
        int titleIconInactive,
        int closeHover,
        int closePressed,
        int shadow,
        int shadowInactive,
        int shadowAmbient
) {
    /** GNOME's default blue, used when the system provides no accent colour. */
    public static final int DEFAULT_ACCENT = 0xFF3584E4;

    private static volatile UnaryOperator<Theme> customizer = UnaryOperator.identity();

    /**
     * An app-wide palette hook (like a Swing look-and-feel tweak): every theme Skui hands out, from
     * {@link #light()}, {@link #dark()} and {@link #fromAppearance}, passes through it. Use the {@code with…}
     * methods to recolour accents, controls and surfaces; leave the window background alone so the frame keeps
     * its light/dark look. Set it before creating windows; {@code null} resets.
     */
    public static void setCustomizer(UnaryOperator<Theme> c) { customizer = c == null ? UnaryOperator.identity() : c; }

    private static Theme customized(Theme t) { return customizer.apply(t); }

    public static Theme light() { return customized(light(DEFAULT_ACCENT, false)); }

    public static Theme dark() { return customized(dark(DEFAULT_ACCENT, false)); }

    public static Theme light(int accent, boolean hc) {
        int text = 0xFF1E1E22;
        int bg = 0xFFFFFFFF;
        return new Theme(false,
                bg, text, hc ? text : 0xFF5E5E66, 0xFFA6A6AE,
                accent, Colors.mix(accent, 0xFFFFFFFF, 0.12f), Colors.mix(accent, 0xFF000000, 0.18f), Colors.readableOn(accent),
                Colors.mix(accent, 0xFF000000, 0.15f),
                0xFFEDEDF0, 0xFFE3E3E7, 0xFFD6D6DC, hc ? 0xFF4A4A52 : 0xFFC9C9D0,
                0xFFFFFFFF, hc ? 0xFF4A4A52 : 0xFFCFCFD6, Colors.withAlpha(accent, 0x80), 0xFFDDDDE2,
                accent, Colors.readableOn(accent), 0xFFDCDCE2, Colors.withAlpha(accent, 0x55), 0x0D000000,
                0xFFFAFAFB, 0xFFF4F4F6, hc ? 0xFF4A4A52 : 0x1F000000, hc ? 0xFF4A4A52 : 0x17000000,
                0xFFF4F4F6, 0x12000000, 0x55000000, 0x80000000, 0xFFF4F4F6, text, // tooltips look like popup menus
                0xFFE01B24, 0xFF2EC27E, 0xFFE5A50A, 0xFF3D8FE0,
                text, 0xFF8E8E96, 0x0E000000, 0x1E000000, 0x30000000, 0xFF2E2E34, 0xFF9A9AA2,
                0xFFE0484C, 0xFFC03538, 0x47000000, 0x2A000000, 0x24000000);
    }

    public static Theme dark(int accent, boolean hc) {
        int text = 0xFFEDEDF0;
        int bg = 0xFF121212; // elevated surfaces (popups) are darker: #070707
        return new Theme(true,
                bg, text, hc ? text : 0xFFA3A3AC, 0xFF6C6C75,
                accent, Colors.mix(accent, 0xFFFFFFFF, 0.14f), Colors.mix(accent, 0xFF000000, 0.20f), Colors.readableOn(accent),
                Colors.mix(accent, 0xFFFFFFFF, 0.30f),
                0xFF2A2A2F, 0xFF34343A, 0xFF404047, hc ? 0xFFC8C8D0 : 0xFF46464E,
                0xFF121214, hc ? 0xFFC8C8D0 : 0xFF46464F, Colors.withAlpha(accent, 0x99), 0xFF3C3C44,
                accent, Colors.readableOn(accent), 0xFF3A3A42, Colors.withAlpha(accent, 0x66), 0x10FFFFFF,
                0xFF111113, 0xFF070707, hc ? 0xFFC8C8D0 : 0x33FFFFFF, hc ? 0xFFC8C8D0 : 0x1FFFFFFF,
                0xFF141416, 0x14FFFFFF, 0x55FFFFFF, 0x88FFFFFF, 0xFF070707, text, // tooltips look like popup menus
                0xFFFF6B6B, 0xFF57E389, 0xFFF8C451, 0xFF62A8F0,
                text, 0xFF85858E, 0x14FFFFFF, 0x26FFFFFF, 0x38FFFFFF, 0xFFDADADF, 0xFF7C7C85,
                0xFFE0484C, 0xFFC03538, 0x80000000, 0x55000000, 0x66000000);
    }

    /** The theme matching the system appearance (NO_PREFERENCE → light), honouring {@code -Dskui.colorScheme}. */
    public static Theme fromAppearance(Appearance a) {
        int accent = a.hasAccentColor() ? a.accentColor() : DEFAULT_ACCENT;
        String forced = System.getProperty("skui.colorScheme", "");
        boolean dark = switch (forced.toLowerCase()) {
            case "dark" -> true;
            case "light" -> false;
            default -> a.prefersDark();
        };
        return customized(dark ? dark(accent, a.highContrast()) : light(accent, a.highContrast()));
    }

    // ---- derived themes ----------------------------------------------------------------------------

    /** Same theme with another accent; hover/pressed/link/focus/selection colours follow from it. */
    public Theme withAccent(int accent) {
        return copy(Map.of(
                "accent", accent,
                "accentHover", Colors.mix(accent, 0xFFFFFFFF, isDark ? 0.14f : 0.12f),
                "accentPressed", Colors.mix(accent, 0xFF000000, isDark ? 0.20f : 0.18f),
                "onAccent", Colors.readableOn(accent),
                "link", isDark ? Colors.mix(accent, 0xFFFFFFFF, 0.45f) : Colors.mix(accent, 0xFF000000, 0.15f),
                "focusRing", Colors.withAlpha(accent, isDark ? 0x99 : 0x80),
                "selection", accent,
                "selectionText", Colors.readableOn(accent),
                "textSelection", Colors.withAlpha(accent, isDark ? 0x66 : 0x55)));
    }

    /** Button / combo / spinner fills and their border. */
    public Theme withControls(int background, int hover, int pressed, int border) {
        return copy(Map.of("controlBackground", background, "controlHover", hover, "controlPressed", pressed, "controlBorder", border));
    }

    /** Text field fill and border. */
    public Theme withInputs(int background, int border) {
        return copy(Map.of("inputBackground", background, "inputBorder", border));
    }

    /** Cards and panels, table headers, slider/switch/progress tracks, row hover and unfocused selection. */
    public Theme withSurfaces(int surface, int header, int track, int hoverRow, int selectionInactive) {
        return copy(Map.of("surface", surface, "headerBackground", header, "trackBackground", track,
                "hoverRow", hoverRow, "selectionInactive", selectionInactive));
    }

    /** The colour that highlights drop targets while something is dragged over them (default: light blue). */
    public Theme withDropTarget(int color) {
        return copy(Map.of("dropTarget", color));
    }

    /** Copies this record replacing the named int tokens. */
    private Theme copy(Map<String, Integer> changes) {
        try {
            RecordComponent[] comps = Theme.class.getRecordComponents();
            Object[] args = new Object[comps.length];
            Class<?>[] types = new Class<?>[comps.length];
            int used = 0;
            for (int i = 0; i < comps.length; i++) {
                types[i] = comps[i].getType();
                Integer v = changes.get(comps[i].getName());
                if (v != null) used++;
                args[i] = v != null ? v : comps[i].getAccessor().invoke(this);
            }
            if (used != changes.size()) throw new IllegalArgumentException("unknown theme token in " + changes.keySet());
            return Theme.class.getDeclaredConstructor(types).newInstance(args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
