package dev.skui.core.theme;

import dev.skui.platform.Appearance;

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
        int accent,
        int accentHover,
        int accentPressed,
        int onAccent,
        int controlBackground,
        int controlBorder,
        int titleText,
        int titleTextInactive,
        int titleButton,
        int titleButtonHover,
        int titleButtonPressed,
        int titleIcon,
        int titleIconInactive,
        int closeHover,
        int closePressed,
        int frameOutline,
        int shadow,
        int shadowInactive,
        int shadowAmbient
) {
    /** GNOME's default blue, used when the system provides no accent colour. */
    public static final int DEFAULT_ACCENT = 0xFF3584E4;

    public static Theme light() { return light(DEFAULT_ACCENT, false); }

    public static Theme dark() { return dark(DEFAULT_ACCENT, false); }

    public static Theme light(int accent, boolean highContrast) {
        int text = 0xFF1E1E22;
        return new Theme(false,
                0xFFFAFAFB,
                text,
                highContrast ? text : 0xFF5E5E66,
                accent,
                Colors.mix(accent, 0xFFFFFFFF, 0.12f),
                Colors.mix(accent, 0xFF000000, 0.18f),
                Colors.readableOn(accent),
                0xFFFFFFFF,
                highContrast ? 0xFF4A4A52 : 0xFF9A9AA3,
                text,
                0xFF8E8E96,
                0x0E000000, 0x1E000000, 0x30000000,
                0xFF2E2E34, 0xFF9A9AA2,
                0xFFE0484C, 0xFFC03538,
                highContrast ? 0x80000000 : 0x1F000000,
                0x47000000, 0x2A000000, 0x24000000);
    }

    public static Theme dark(int accent, boolean highContrast) {
        int text = 0xFFEDEDF0;
        return new Theme(true,
                0xFF242428,
                text,
                highContrast ? text : 0xFFA3A3AC,
                accent,
                Colors.mix(accent, 0xFFFFFFFF, 0.14f),
                Colors.mix(accent, 0xFF000000, 0.20f),
                Colors.readableOn(accent),
                0xFF2E2E33,
                highContrast ? 0xFFC8C8D0 : 0xFF6E6E78,
                text,
                0xFF85858E,
                0x14FFFFFF, 0x26FFFFFF, 0x38FFFFFF,
                0xFFDADADF, 0xFF7C7C85,
                0xFFE0484C, 0xFFC03538,
                highContrast ? 0x99FFFFFF : 0x24FFFFFF,
                0x80000000, 0x55000000, 0x66000000);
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
        return dark ? dark(accent, a.highContrast()) : light(accent, a.highContrast());
    }
}
