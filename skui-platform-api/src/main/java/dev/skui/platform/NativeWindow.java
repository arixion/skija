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

    /** What the render layer should draw into. */
    SurfaceTarget surfaceTarget();

    @Override
    void close();
}
