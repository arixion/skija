package dev.skui.platform.wayland;

import dev.skui.platform.CursorShape;
import dev.skui.platform.FrameConfig;
import dev.skui.platform.HitRegion;
import dev.skui.platform.Insets;
import dev.skui.platform.NativeWindow;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.PlatformEventListener;
import dev.skui.platform.ResizeEdge;
import dev.skui.platform.SurfaceTarget;
import dev.skui.platform.WindowAction;
import dev.skui.platform.WindowSpec;
import dev.skui.platform.WindowState;
import dev.skui.platform.wayland.protocol.WlInterface;
import dev.skui.platform.wayland.protocol.WlMessage;
import dev.skui.platform.wayland.protocol.WlProxy;

import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * An xdg_toplevel with a Skui-drawn frame. The surface is the visible frame plus transparent shadow
 * margins; {@code xdg_surface.set_window_geometry} tells the compositor where the real window is, so
 * snapping, tiling and maximize work exactly as for native windows. Rendering uses wl_shm (EGL: phase 2).
 */
final class WaylandWindow implements NativeWindow, SurfaceTarget.Raster {

    private static final int MAX_BUFFERS = 3;

    private final WaylandPlatform platform;
    final PlatformEventListener listener;
    final WlProxy surface;
    private final WlProxy xdgSurface;
    private final WlProxy toplevel;
    private WlProxy decoration;
    private WlProxy frameCallback;

    /** Size of the visible window (xdg window geometry), logical px. */
    private int geomWidth, geomHeight;
    /** Fixed size of a non-resizable window (0 = no maximum); the minimum must never exceed it. */
    private int maxWidth, maxHeight;
    private int scale = 1, committedScale = 1;
    private FrameConfig frame;
    private Insets margins = Insets.ZERO;

    // Double-buffered state from xdg_toplevel.configure, applied on xdg_surface.configure.
    private int pendingWidth, pendingHeight;
    private Set<Integer> pendingStates = Set.of();
    private Set<WindowAction> capabilities = EnumSet.allOf(WindowAction.class);
    private WindowState state = WindowState.INITIAL;

    private boolean configured, closed, hidden;
    private boolean frameWanted, deliveryScheduled;
    private boolean geometryDirty = true;
    CursorShape cursor = CursorShape.DEFAULT;

    private final List<ShmBuffer> buffers = new ArrayList<>();
    private ShmBuffer current;

    WaylandWindow(WaylandPlatform platform, WindowSpec spec, PlatformEventListener listener) {
        this.platform = platform;
        this.listener = listener;
        this.geomWidth = spec.width();
        this.geomHeight = spec.height();

        surface = platform.compositor.request("create_surface");
        surface.on(this::onSurfaceEvent);
        xdgSurface = platform.wmBase.request("get_xdg_surface", surface);
        xdgSurface.on(this::onXdgSurfaceEvent);
        toplevel = xdgSurface.request("get_toplevel");
        toplevel.on(this::onToplevelEvent);

        // Compositors with server-side decorations (KDE, wlroots…) must not add their own frame.
        if (platform.decorationManager != null) {
            decoration = platform.decorationManager.request("get_toplevel_decoration", toplevel);
            decoration.on((p, ev, a) -> { /* configure(mode): we always draw our own frame */ });
            decoration.request("set_mode", decoration.iface().enumValue("mode", "client_side"));
        }

        toplevel.request("set_title", spec.title());
        toplevel.request("set_app_id", "dev.skui");
        toplevel.request("set_min_size", 160, 100);
        if (!spec.resizable()) {
            maxWidth = geomWidth;
            maxHeight = geomHeight;
            toplevel.request("set_max_size", geomWidth, geomHeight);
            toplevel.request("set_min_size", geomWidth, geomHeight);
        }
        surface.request("commit"); // initial commit without a buffer triggers the first configure
    }

    // ---- protocol events ---------------------------------------------------------------------

    private void onSurfaceEvent(WlProxy p, WlMessage ev, Object[] a) {
        if (ev.name().equals("preferred_buffer_scale")) {
            int s = Math.max(1, (Integer) a[0]);
            if (s != scale) {
                scale = s;
                platform.post(this, new PlatformEvent.ScaleChanged(scale));
                forceFrame();
            }
        }
    }

    private void onToplevelEvent(WlProxy p, WlMessage ev, Object[] a) {
        switch (ev.name()) {
            case "configure" -> {
                pendingWidth = (Integer) a[0];
                pendingHeight = (Integer) a[1];
                ByteBuffer bb = ByteBuffer.wrap((byte[]) a[2]).order(ByteOrder.nativeOrder());
                HashSet<Integer> states = new java.util.HashSet<Integer>();
                while (bb.remaining() >= 4) states.add(bb.getInt());
                pendingStates = states;
            }
            case "wm_capabilities" -> {
                ByteBuffer bb = ByteBuffer.wrap((byte[]) a[0]).order(ByteOrder.nativeOrder());
                WlInterface ti = toplevel.iface();
                EnumSet<WindowAction> caps = EnumSet.noneOf(WindowAction.class);
                while (bb.remaining() >= 4) {
                    int c = bb.getInt();
                    if (c == ti.enumValue("wm_capabilities", "window_menu")) caps.add(WindowAction.WINDOW_MENU);
                    else if (c == ti.enumValue("wm_capabilities", "maximize")) caps.add(WindowAction.MAXIMIZE);
                    else if (c == ti.enumValue("wm_capabilities", "fullscreen")) caps.add(WindowAction.FULLSCREEN);
                    else if (c == ti.enumValue("wm_capabilities", "minimize")) caps.add(WindowAction.MINIMIZE);
                }
                capabilities = caps; // applied with the next xdg_surface.configure
            }
            case "close" -> platform.post(this, new PlatformEvent.CloseRequested());
            default -> { /* configure_bounds */ }
        }
    }

    private void onXdgSurfaceEvent(WlProxy p, WlMessage ev, Object[] a) {
        if (!ev.name().equals("configure")) return;
        xdgSurface.request("ack_configure", a[0]);

        WlInterface ti = toplevel.iface();
        WindowState next = new WindowState(
                pendingStates.contains(ti.enumValue("state", "maximized")),
                pendingStates.contains(ti.enumValue("state", "fullscreen")),
                pendingStates.contains(ti.enumValue("state", "activated")),
                pendingStates.contains(ti.enumValue("state", "tiled_top")),
                pendingStates.contains(ti.enumValue("state", "tiled_bottom")),
                pendingStates.contains(ti.enumValue("state", "tiled_left")),
                pendingStates.contains(ti.enumValue("state", "tiled_right")),
                Set.copyOf(capabilities));
        boolean stateChanged = !next.equals(state);
        state = next;

        int oldW = width(), oldH = height();
        if (pendingWidth > 0 && pendingHeight > 0) {
            geomWidth = pendingWidth;
            geomHeight = pendingHeight;
        }
        updateMargins();
        configured = true;
        if (stateChanged) platform.post(this, new PlatformEvent.StateChanged(state));
        if (width() != oldW || height() != oldH) platform.post(this, new PlatformEvent.Resized(width(), height()));
        forceFrame(); // every configure must be answered with a commit
    }

    /** Shadow margins only where the window floats free; none when maximized, fullscreen or on tiled sides. */
    private void updateMargins() {
        Insets m = frame == null ? Insets.ZERO : frame.effectiveMargins(state);
        if (!m.equals(margins)) {
            margins = m;
            geometryDirty = true;
        }
    }

    HitRegion hitTest(double x, double y) {
        if (frame == null) return HitRegion.CLIENT;
        try {
            HitRegion r = frame.hitTester().hitTest(x, y);
            return r == null ? HitRegion.CLIENT : r;
        } catch (RuntimeException e) {
            return HitRegion.CLIENT;
        }
    }

    // ---- frame scheduling --------------------------------------------------------------------

    @Override
    public void requestFrame() {
        frameWanted = true;
        if (configured && frameCallback == null) scheduleDelivery();
    }

    private void forceFrame() {
        frameWanted = true;
        scheduleDelivery();
    }

    private void scheduleDelivery() {
        if (deliveryScheduled || hidden) return;
        deliveryScheduled = true;
        platform.defer(() -> {
            deliveryScheduled = false;
            if (frameWanted && configured && !closed && !hidden) {
                frameWanted = false;
                listener.onEvent(this, new PlatformEvent.FrameRequested(System.nanoTime()));
            }
        });
    }

    // ---- SurfaceTarget.Raster ----------------------------------------------------------------

    @Override
    public MemorySegment acquire(int dw, int dh) {
        current = null;
        for (Iterator<ShmBuffer> it = buffers.iterator(); it.hasNext(); ) {
            ShmBuffer b = it.next();
            if (b.width != dw || b.height != dh) {
                it.remove();
                if (b.busy) b.retired = true; else b.destroy();
            } else if (!b.busy && current == null) {
                current = b;
            }
        }
        if (current == null) {
            current = new ShmBuffer(platform.shm, dw, dh);
            if (buffers.size() < MAX_BUFFERS) buffers.add(current); else current.retired = true;
        }
        return current.pixels;
    }

    @Override public int rowBytes() { return current.stride; }

    @Override public PixelFormat format() { return PixelFormat.BGRA_8888; }

    @Override
    public void present() {
        if (current == null || closed) return;
        if (geometryDirty) applyGeometry();
        surface.request("attach", current.buffer, 0, 0);
        if (scale != committedScale) {
            surface.request("set_buffer_scale", scale);
            committedScale = scale;
        }
        surface.request("damage_buffer", 0, 0, Integer.MAX_VALUE, Integer.MAX_VALUE);
        if (frameCallback == null) {
            frameCallback = surface.request("frame");
            frameCallback.on((p, ev, a) -> {
                p.destroyLocal();
                frameCallback = null;
                if (frameWanted) scheduleDelivery();
            });
        }
        surface.request("commit");
        current.busy = true;
        current = null;
    }

    /** Window geometry = visible frame; input region = frame grown by the outer resize band. */
    private void applyGeometry() {
        geometryDirty = false;
        Insets m = margins;
        xdgSurface.request("set_window_geometry", m.left(), m.top(), geomWidth, geomHeight);

        int band = frame == null ? 0 : frame.outerResizeBand();
        int bl = Math.min(band, m.left()), bt = Math.min(band, m.top());
        int br = Math.min(band, m.right()), bb = Math.min(band, m.bottom());
        WlProxy region = platform.compositor.request("create_region");
        region.request("add", m.left() - bl, m.top() - bt, geomWidth + bl + br, geomHeight + bt + bb);
        surface.request("set_input_region", region);
        region.request("destroy");
    }

    // ---- NativeWindow --------------------------------------------------------------------------

    @Override public int width() { return geomWidth + margins.left() + margins.right(); }
    @Override public int height() { return geomHeight + margins.top() + margins.bottom(); }
    @Override public float scale() { return scale; }
    @Override public void setTitle(String title) { toplevel.request("set_title", title); }
    @Override public SurfaceTarget surfaceTarget() { return this; }
    @Override public Insets frameMargins() { return margins; }
    @Override public WindowState state() { return state; }
    boolean isClosed() { return closed; }

    @Override
    public void setFrame(FrameConfig config) {
        int oldW = width(), oldH = height();
        this.frame = config;
        updateMargins();
        geometryDirty = true;
        if (configured && (width() != oldW || height() != oldH)) {
            platform.post(this, new PlatformEvent.Resized(width(), height()));
        }
        requestFrame();
    }

    @Override
    public void setParent(NativeWindow parent) {
        toplevel.request("set_parent", parent instanceof WaylandWindow w ? w.toplevel : null);
    }

    @Override
    public void setMinimumSize(int width, int height) {
        // xdg-shell: a minimum larger than the maximum is a protocol error that kills the connection.
        int w = Math.max(1, width), h = Math.max(1, height);
        if (maxWidth > 0) w = Math.min(w, maxWidth);
        if (maxHeight > 0) h = Math.min(h, maxHeight);
        toplevel.request("set_min_size", w, h);
    }

    @Override
    public void show() {
        if (!hidden) return;
        hidden = false;
        configured = false;
        surface.request("commit"); // new configure cycle
    }

    @Override
    public void hide() {
        if (hidden) return;
        hidden = true;
        surface.request("attach", null, 0, 0);
        surface.request("commit");
    }

    @Override
    public void setCursor(CursorShape cursor) {
        if (this.cursor == cursor) return;
        this.cursor = cursor;
        platform.cursorChanged(this);
    }

    @Override
    public void beginMove() {
        if (platform.seat() != null) toplevel.request("move", platform.seat(), platform.lastInputSerial);
    }

    @Override
    public void beginResize(ResizeEdge edge) {
        if (platform.seat() == null) return;
        String name = switch (edge) {
            case TOP -> "top";
            case BOTTOM -> "bottom";
            case LEFT -> "left";
            case RIGHT -> "right";
            case TOP_LEFT -> "top_left";
            case TOP_RIGHT -> "top_right";
            case BOTTOM_LEFT -> "bottom_left";
            case BOTTOM_RIGHT -> "bottom_right";
        };
        toplevel.request("resize", platform.seat(), platform.lastInputSerial, toplevel.iface().enumValue("resize_edge", name));
    }

    @Override
    public void showWindowMenu(int x, int y) {
        if (platform.seat() != null && state.can(WindowAction.WINDOW_MENU)) {
            // Position is relative to the window geometry, not the surface.
            toplevel.request("show_window_menu", platform.seat(), platform.lastInputSerial, x - margins.left(), y - margins.top());
        }
    }

    @Override
    public void setMaximized(boolean max) { toplevel.request(max ? "set_maximized" : "unset_maximized"); }

    @Override
    public void setFullscreen(boolean fs) {
        if (fs) toplevel.request("set_fullscreen", (Object) null); else toplevel.request("unset_fullscreen");
    }

    @Override
    public void minimize() { toplevel.request("set_minimized"); }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        platform.windows.remove(surface.ptr().address());
        if (frameCallback != null) { frameCallback.destroyLocal(); frameCallback = null; }
        if (decoration != null) decoration.request("destroy");
        toplevel.request("destroy");
        xdgSurface.request("destroy");
        surface.request("destroy");
        for (ShmBuffer b : buffers) b.destroy();
        buffers.clear();
        platform.client.flush();
    }
}
