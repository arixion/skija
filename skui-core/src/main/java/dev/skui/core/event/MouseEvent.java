package dev.skui.core.event;

import dev.skui.platform.PlatformEvent.MouseButton;

/** Pointer event in the receiving component's local coordinates. */
public final class MouseEvent extends InputEvent {
    public enum Type { PRESSED, RELEASED, CLICKED, MOVED, DRAGGED, ENTERED, EXITED }

    private final Type type;
    private final float x, y, rootX, rootY;
    private final MouseButton button;
    private final int clickCount;

    public MouseEvent(Type type, float x, float y, float rootX, float rootY, MouseButton button, int clickCount, int mods) {
        super(mods);
        this.type = type;
        this.x = x;
        this.y = y;
        this.rootX = rootX;
        this.rootY = rootY;
        this.button = button;
        this.clickCount = clickCount;
    }

    public Type type() { return type; }
    public float x() { return x; }
    public float y() { return y; }
    /** Position in window-content (root pane) coordinates. */
    public float rootX() { return rootX; }
    public float rootY() { return rootY; }
    public MouseButton button() { return button; }
    public int clickCount() { return clickCount; }
    public boolean isLeft() { return button == MouseButton.LEFT; }
    public boolean isRight() { return button == MouseButton.RIGHT; }

    /** Same event re-expressed relative to a component whose root origin is (ox, oy). */
    public MouseEvent relativeTo(float ox, float oy) {
        return new MouseEvent(type, rootX - ox, rootY - oy, rootX, rootY, button, clickCount, mods());
    }

    public MouseEvent withType(Type t) {
        return new MouseEvent(t, x, y, rootX, rootY, button, clickCount, mods());
    }

    @Override public String toString() { return "MouseEvent[" + type + " " + x + "," + y + " " + button + " x" + clickCount + "]"; }
}
