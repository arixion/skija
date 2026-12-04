package dev.skui.core.geom;

/** An axis-aligned rectangle in logical pixels. */
public record Rect(float x, float y, float width, float height) {
    public boolean contains(float px, float py) { return px >= x && py >= y && px < x + width && py < y + height; }

    public float right() { return x + width; }

    public float bottom() { return y + height; }

    public Rect translate(float dx, float dy) { return new Rect(x + dx, y + dy, width, height); }
}
