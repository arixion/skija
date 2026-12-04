package dev.skui.platform.headless;

import dev.skui.platform.CursorShape;
import dev.skui.platform.FrameConfig;
import dev.skui.platform.HitRegion;
import dev.skui.platform.Insets;
import dev.skui.platform.WindowState;
import dev.skui.platform.ResizeEdge;
import dev.skui.platform.NativeWindow;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.PlatformEventListener;
import dev.skui.platform.SurfaceTarget;
import dev.skui.platform.WindowSpec;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

/** A window backed by a single RGBA buffer in native memory. */
public final class HeadlessWindow implements NativeWindow, SurfaceTarget.Raster {

    private final PlatformEventListener listener;
    private final float scale;
    private String title;
    private int width, height;
    private boolean visible, frameRequested, closed;
    private FrameConfig frame;
    private WindowState state = WindowState.INITIAL;
    private CursorShape cursor = CursorShape.DEFAULT;

    private Arena arena;
    private MemorySegment pixels;
    private int deviceWidth, deviceHeight;
    private int presentCount;

    HeadlessWindow(WindowSpec spec, PlatformEventListener listener, float scale) {
        this.listener = listener;
        this.scale = scale;
        this.title = spec.title();
        this.width = spec.width();
        this.height = spec.height();
    }

    // ---- NativeWindow ------------------------------------------------------------------------

    @Override public int width() { Insets m = frameMargins(); return width + m.left() + m.right(); }
    @Override public int height() { Insets m = frameMargins(); return height + m.top() + m.bottom(); }
    @Override public float scale() { return scale; }
    @Override public void setTitle(String title) { this.title = title; }
    @Override public void show() { visible = true; }

    private int minWidth, minHeight;

    @Override public void setMinimumSize(int width, int height) { minWidth = width; minHeight = height; }

    /** The last minimum size requested (0 if none). */
    public int minimumWidth() { return minWidth; }
    public int minimumHeight() { return minHeight; }
    @Override public void hide() { visible = false; }
    @Override public void requestFrame() { frameRequested = true; }
    @Override public void setCursor(CursorShape cursor) { this.cursor = cursor; }
    @Override public SurfaceTarget surfaceTarget() { return this; }
    @Override public void setFrame(FrameConfig config) { this.frame = config; }
    @Override public Insets frameMargins() {
        return frame == null ? Insets.ZERO : frame.effectiveMargins(state);
    }
    @Override public WindowState state() { return state; }
    @Override public void beginMove() {}
    @Override public void beginResize(ResizeEdge edge) {}
    @Override public void showWindowMenu(int x, int y) {}
    @Override public void setMaximized(boolean maximized) {
        setState(new WindowState(maximized, state.fullscreen(), state.active(), false, false, false, false, state.capabilities()));
    }
    @Override public void setFullscreen(boolean fullscreen) {
        setState(new WindowState(state.maximized(), fullscreen, state.active(), false, false, false, false, state.capabilities()));
    }
    @Override public void minimize() {}

    private NativeWindow parent;
    @Override public void setParent(NativeWindow parent) { this.parent = parent; }
    public NativeWindow parent() { return parent; }

    /** Simulates the window manager changing state (maximize, snap, focus…). */
    public void setState(WindowState newState) {
        this.state = newState;
        dispatch(new PlatformEvent.StateChanged(newState));
    }

    /** Asks the installed hit-tester, as the platform would on pointer input. */
    public HitRegion hitTest(double x, double y) {
        return frame == null ? HitRegion.CLIENT : frame.hitTester().hitTest(x, y);
    }

    public String title() { return title; }
    public boolean isVisible() { return visible; }
    public CursorShape cursor() { return cursor; }

    /** Simulates the user resizing the window; sizes are of the visible frame. */
    public void resize(int w, int h) {
        this.width = w;
        this.height = h;
        dispatch(new PlatformEvent.Resized(w, h));
    }

    /** Injects an event as if it came from the OS. */
    public void dispatch(PlatformEvent event) {
        listener.onEvent(this, event);
    }

    void deliverPendingFrame() {
        if (frameRequested && !closed) {
            frameRequested = false;
            dispatch(new PlatformEvent.FrameRequested(System.nanoTime()));
        }
    }

    // ---- SurfaceTarget.Raster ----------------------------------------------------------------

    @Override
    public MemorySegment acquire(int dw, int dh) {
        if (pixels == null || dw != deviceWidth || dh != deviceHeight) {
            if (arena != null) arena.close();
            arena = Arena.ofShared();
            pixels = arena.allocate((long) dw * dh * 4, 64);
            deviceWidth = dw;
            deviceHeight = dh;
        }
        return pixels;
    }

    @Override public int rowBytes() { return deviceWidth * 4; }
    @Override public PixelFormat format() { return PixelFormat.RGBA_8888; }
    @Override public void present() { presentCount++; }

    /** Last presented frame (RGBA premultiplied), or {@code null} if nothing has been drawn. */
    public MemorySegment pixels() { return pixels; }
    public int deviceWidth() { return deviceWidth; }
    public int deviceHeight() { return deviceHeight; }
    public int presentCount() { return presentCount; }

    @Override
    public void close() {
        closed = true;
        if (arena != null) {
            arena.close();
            arena = null;
            pixels = null;
        }
    }
}
