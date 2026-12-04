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

    /**
     * A key press/release. {@code keySym} is the layout-mapped symbol (see {@link Keys}); {@code scanCode}
     * the hardware key. Printable input additionally arrives as {@link TextInput}.
     */
    record Key(int scanCode, int keySym, boolean pressed, boolean repeat, int mods) implements PlatformEvent {}

    /** Committed text (after keyboard layout and IME processing). */
    record TextInput(String text) implements PlatformEvent {}

    record ImePreedit(String text, int cursorBegin, int cursorEnd) implements PlatformEvent {}

    record FocusChanged(boolean focused) implements PlatformEvent {}

    record Resized(int width, int height) implements PlatformEvent {}

    record ScaleChanged(float scale) implements PlatformEvent {}

    /** Maximized/fullscreen/tiled/active state or WM capabilities changed. */
    record StateChanged(WindowState state) implements PlatformEvent {}

    record CloseRequested() implements PlatformEvent {}

    /**
     * Something dragged from another application (e.g. files from the file manager) entered the window.
     * {@code mimeTypes} says what it offers; the data itself only arrives with {@link Dropped}.
     */
    record DragEntered(double x, double y, java.util.List<String> mimeTypes) implements PlatformEvent {}

    record DragMoved(double x, double y) implements PlatformEvent {}

    /** The drag left the window or was cancelled. */
    record DragExited() implements PlatformEvent {}

    /**
     * The drag was dropped. {@code uris} are the entries of a {@code text/uri-list} (files arrive as
     * {@code file://} URIs); {@code text} is the plain-text form, or null.
     */
    record Dropped(double x, double y, java.util.List<String> uris, String text) implements PlatformEvent {}

    /** The compositor is ready for a new frame; draw now. */
    record FrameRequested(long frameTimeNanos) implements PlatformEvent {}
}
