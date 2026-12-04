package dev.skui.core.geom;

/** Padding around content, in logical pixels. */
public record Insets(float top, float left, float bottom, float right) {
    public static final Insets ZERO = new Insets(0, 0, 0, 0);

    public static Insets of(float all) { return new Insets(all, all, all, all); }

    public static Insets of(float vertical, float horizontal) { return new Insets(vertical, horizontal, vertical, horizontal); }

    public float horizontal() { return left + right; }

    public float vertical() { return top + bottom; }
}
