package dev.skui.platform;

/** Logical-pixel insets. */
public record Insets(int top, int left, int bottom, int right) {
    public static final Insets ZERO = new Insets(0, 0, 0, 0);

    public static Insets uniform(int v) { return new Insets(v, v, v, v); }
}
