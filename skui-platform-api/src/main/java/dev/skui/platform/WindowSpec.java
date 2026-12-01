package dev.skui.platform;

/** Creation parameters for a top-level window. Sizes are of the visible frame, in logical pixels. */
public record WindowSpec(String title, int width, int height, boolean resizable, Decorations decorations) {

    public enum Decorations {
        /** Skui draws the frame (title bar, buttons, shadow); the OS never adds its own. */
        CUSTOM,
        /** Bare surface without frame behaviour (splash screens, overlays). */
        NONE
    }

    public static WindowSpec of(String title, int width, int height) {
        return new WindowSpec(title, width, height, true, Decorations.CUSTOM);
    }
}
