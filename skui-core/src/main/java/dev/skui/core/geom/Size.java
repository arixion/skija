package dev.skui.core.geom;

/** A width/height pair in logical pixels. */
public record Size(float width, float height) {
    public static final Size ZERO = new Size(0, 0);
    public static final float MAX = 1e6f;
    public static final Size UNBOUNDED = new Size(MAX, MAX);

    public Size grow(float dw, float dh) { return new Size(width + dw, height + dh); }

    public Size max(Size o) { return new Size(Math.max(width, o.width), Math.max(height, o.height)); }
}
