package dev.skui.platform;

/**
 * The user's system-wide appearance preferences (from the XDG Desktop Portal on Linux, the registry on
 * Windows, NSAppearance on macOS).
 *
 * @param colorScheme  light/dark preference
 * @param accentColor  ARGB accent colour, or {@code 0} if the system does not provide one
 * @param highContrast whether the user asked for increased contrast
 */
public record Appearance(ColorScheme colorScheme, int accentColor, boolean highContrast) {

    public enum ColorScheme { NO_PREFERENCE, LIGHT, DARK }

    public static final Appearance DEFAULT = new Appearance(ColorScheme.NO_PREFERENCE, 0, false);

    public boolean prefersDark() { return colorScheme == ColorScheme.DARK; }

    public boolean hasAccentColor() { return accentColor != 0; }

    public Appearance withColorScheme(ColorScheme s) { return new Appearance(s, accentColor, highContrast); }
    public Appearance withAccentColor(int argb) { return new Appearance(colorScheme, argb, highContrast); }
    public Appearance withHighContrast(boolean hc) { return new Appearance(colorScheme, accentColor, hc); }
}
