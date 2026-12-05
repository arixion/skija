package dev.skui.platform;

/** A native top-level surface. All methods must be called on the platform loop thread. */
public interface NativeWindow extends AutoCloseable {

    /** Logical width of the whole drawable surface (visible frame plus {@link #frameMargins()}). */
    int width();

    /** Logical height of the whole drawable surface (visible frame plus {@link #frameMargins()}). */
    int height();

    /** Device pixels per logical pixel (may be fractional, e.g. 1.25). */
    float scale();

    void setTitle(String title);

    void show();

    void hide();

    /** Asks for a {@link PlatformEvent.FrameRequested} at the next vsync-aligned opportunity. */
    void requestFrame();

    void setCursor(CursorShape cursor);

    /**
     * Enables the toolkit-drawn frame. Skui never uses OS title bars; the platform still provides native
     * behaviour (move/snap, resize, double-click maximize, window menu) by consulting the hit-tester.
     */
    void setFrame(FrameConfig config);

    /**
     * Transparent margins currently around the visible frame, inside {@link #width()}×{@link #height()}.
     * Already adjusted for maximized/tiled/fullscreen state.
     */
    Insets frameMargins();

    WindowState state();

    /** Starts a compositor-driven interactive move (e.g. for custom drag areas such as tab strips). */
    void beginMove();

    /** Starts a compositor-driven interactive resize from the given edge. */
    void beginResize(ResizeEdge edge);

    /** Shows the system window menu at a window-surface position, if supported. */
    void showWindowMenu(int x, int y);

    void setMaximized(boolean maximized);

    default boolean isMaximized() { return state().maximized(); }

    void setFullscreen(boolean fullscreen);

    void minimize();

    /** Makes this window a transient child of {@code parent} (dialogs): stays above it, centred by the WM. */
    default void setParent(NativeWindow parent) {}

    /** Minimum size of the visible frame, in logical pixels. */
    default void setMinimumSize(int width, int height) {}

    /**
     * The application icon for the taskbar, Alt+Tab and the window menu: a square image, {@code size}×{@code size},
     * rows top to bottom, 4 bytes per pixel in B, G, R, A order, alpha not premultiplied. Backends whose desktop
     * takes the icon from elsewhere (Wayland: the .desktop entry for the app id) ignore it.
     */
    default void setIcon(int size, byte[] bgra) {}

    /**
     * True if the system itself rounds the corners of this window (Windows 11 does for borderless windows). The
     * frame is then painted square, so the app's own rounding doesn't leave marks inside the system's.
     */
    default boolean systemRoundsCorners() { return false; }

    /** The native window handle (an HWND on Windows) for embedding native child windows, or 0. */
    default long handle() { return 0; }

    /** What the render layer should draw into. */
    SurfaceTarget surfaceTarget();

    @Override
    void close();
}
