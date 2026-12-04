package dev.skui.core.event;

/** Wheel/touchpad scroll. Deltas are in logical pixels (positive = content moves up/left). */
public final class ScrollEvent extends InputEvent {
    private final float x, y, dx, dy;

    public ScrollEvent(float x, float y, float dx, float dy, int mods) {
        super(mods);
        this.x = x;
        this.y = y;
        this.dx = dx;
        this.dy = dy;
    }

    public float x() { return x; }
    public float y() { return y; }
    public float dx() { return dx; }
    public float dy() { return dy; }
}
