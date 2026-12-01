package dev.skui.platform;

/** Raw events produced by a backend. Coordinates are logical pixels relative to the window content. */
public sealed interface PlatformEvent {

    /** Modifier bit flags. */
    final class Mods {
        public static final int SHIFT = 1, CTRL = 1 << 1, ALT = 1 << 2, META = 1 << 3, CAPS_LOCK = 1 << 4, NUM_LOCK = 1 << 5;
        private Mods() {}
    }

    enum MouseButton { LEFT, MIDDLE, RIGHT, BACK, FORWARD, OTHER }

    record MouseMoved(double x, double y, int mods) implements PlatformEvent {}

    record MouseButtonEvent(double x, double y, MouseButton button, boolean pressed, int mods) implements PlatformEvent {}

    record MouseEntered(double x, double y) implements PlatformEvent {}

    record MouseExited() implements PlatformEvent {}

    /** {@code precise} deltas in logical pixels; {@code discreteX/Y} in wheel notches (0 for touchpads). */
    record Scroll(double x, double y, double deltaX, double deltaY, int discreteX, int discreteY, int mods) implements PlatformEvent {}

    /** {@code keyCode} is the platform-neutral physical key (see a later KeyCode table); {@code keySym} the layout-mapped symbol. */
    record Key(int keyCode, int keySym, boolean pressed, boolean repeat, int mods) implements PlatformEvent {}

    /** Committed text (after keyboard layout and IME processing). */
    record TextInput(String text) implements PlatformEvent {}

    record ImePreedit(String text, int cursorBegin, int cursorEnd) implements PlatformEvent {}

    record FocusChanged(boolean focused) implements PlatformEvent {}

    record Resized(int width, int height) implements PlatformEvent {}

    record ScaleChanged(float scale) implements PlatformEvent {}

    /** Maximized/fullscreen/tiled/active state or WM capabilities changed. */
    record StateChanged(WindowState state) implements PlatformEvent {}

    record CloseRequested() implements PlatformEvent {}

    /** The compositor is ready for a new frame; draw now. */
    record FrameRequested(long frameTimeNanos) implements PlatformEvent {}
}
