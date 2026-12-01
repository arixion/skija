package dev.skui.platform.wayland;

import dev.skui.platform.Appearance;
import dev.skui.platform.CursorShape;
import dev.skui.platform.HitRegion;
import dev.skui.platform.WindowAction;
import dev.skui.platform.Platform;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.PlatformEvent.MouseButton;
import dev.skui.platform.PlatformEventListener;
import dev.skui.platform.WindowSpec;
import dev.skui.platform.linux.ffm.LibC;
import dev.skui.platform.linux.portal.PortalAppearance;
import dev.skui.platform.wayland.ffm.LibWayland;
import dev.skui.platform.wayland.protocol.WlClient;
import dev.skui.platform.wayland.protocol.WlInterface;
import dev.skui.platform.wayland.protocol.WlMessage;
import dev.skui.platform.wayland.protocol.WlProtocols;
import dev.skui.platform.wayland.protocol.WlProxy;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import static java.lang.foreign.ValueLayout.*;

/**
 * Wayland backend built purely on FFM. Binds the core globals, runs the poll()-based event loop
 * and translates seat input into {@link PlatformEvent}s.
 */
public final class WaylandPlatform implements Platform {

    private record Global(int name, String iface, int version) {}

    final WlProtocols protocols;
    final WlClient client;
    private final Map<String, Global> globals = new HashMap<>();
    final WlProxy registry;
    final WlProxy compositor;
    final WlProxy shm;
    final WlProxy wmBase;
    private WlProxy seat;
    private WlProxy pointer;
    private final WlProxy cursorShapeManager;
    final WlProxy decorationManager;
    private WlProxy cursorShapeDevice;

    final Map<Long, WaylandWindow> windows = new HashMap<>();
    private final ArrayDeque<Runnable> deferred = new ArrayDeque<>();
    private final int wakeFd;
    private final PortalAppearance portal;
    private final List<Consumer<Appearance>> appearanceListeners = new CopyOnWriteArrayList<>();
    private volatile boolean running;

    // Pointer state
    private WaylandWindow pointerFocus;
    private int pointerEnterSerial;
    int lastInputSerial;
    private double pointerX, pointerY;
    private double scrollDX, scrollDY;
    private int scrollDiscreteX120, scrollDiscreteY120;
    private boolean scrollPending;
    private HitRegion pointerRegion = HitRegion.CLIENT;
    /** A button whose press triggered a native frame action; its release is swallowed. */
    private int swallowedButton = -1;
    private int lastCaptionClickTime = Integer.MIN_VALUE / 2;
    private WaylandWindow lastCaptionClickWindow;
    private static final int DOUBLE_CLICK_MS = 400;

    public WaylandPlatform() {
        this.protocols = WlProtocols.loadBundled();
        WlClient c = WlClient.connect(protocols);
        if (c == null) throw new IllegalStateException("Cannot connect to the Wayland compositor ($WAYLAND_DISPLAY)");
        this.client = c;

        registry = client.displayProxy().request("get_registry");
        registry.on((p, ev, args) -> {
            if (ev.name().equals("global")) {
                String iface = (String) args[1];
                globals.put(iface, new Global((Integer) args[0], iface, (Integer) args[2]));
            }
        });
        client.roundtrip();

        compositor = bindRequired("wl_compositor", 6);
        shm = bindRequired("wl_shm", 1);
        wmBase = bindRequired("xdg_wm_base", 6);
        wmBase.on((p, ev, args) -> {
            if (ev.name().equals("ping")) p.request("pong", args[0]);
        });
        cursorShapeManager = bindOptional("wp_cursor_shape_manager_v1", 1);
        decorationManager = bindOptional("zxdg_decoration_manager_v1", 1);
        WlProxy s = bindOptional("wl_seat", 8);
        if (s != null) {
            seat = s;
            seat.on(this::onSeatEvent);
        }
        client.roundtrip(); // receive seat capabilities

        wakeFd = LibC.eventfd(0, LibC.EFD_CLOEXEC | LibC.EFD_NONBLOCK);
        if (wakeFd < 0) throw new IllegalStateException("eventfd failed");

        portal = PortalAppearance.open();
        if (portal != null) portal.setListener(a -> appearanceListeners.forEach(l -> l.accept(a)));
    }

    private WlProxy bindRequired(String iface, int maxVersion) {
        WlProxy p = bindOptional(iface, maxVersion);
        if (p == null) throw new IllegalStateException("Compositor lacks required global " + iface);
        return p;
    }

    private WlProxy bindOptional(String iface, int maxVersion) {
        Global g = globals.get(iface);
        if (g == null || !protocols.has(iface)) return null;
        WlInterface wi = protocols.get(iface);
        return registry.bind(g.name(), wi, Math.min(Math.min(g.version(), maxVersion), wi.version()));
    }

    @Override public String id() { return "wayland"; }

    @Override public Appearance appearance() { return portal == null ? Appearance.DEFAULT : portal.appearance(); }
    @Override public void addAppearanceListener(Consumer<Appearance> l) { appearanceListeners.add(l); }
    @Override public void removeAppearanceListener(Consumer<Appearance> l) { appearanceListeners.remove(l); }

    @Override
    public WaylandWindow createWindow(WindowSpec spec, PlatformEventListener listener) {
        WaylandWindow w = new WaylandWindow(this, spec, listener);
        windows.put(w.surface.ptr().address(), w);
        return w;
    }

    WlProxy seat() { return seat; }

    /** Queues work to run after the current dispatch batch, outside native upcalls. */
    void defer(Runnable r) { deferred.add(r); }

    void post(WaylandWindow w, PlatformEvent e) {
        defer(() -> {
            if (!w.isClosed()) w.listener.onEvent(w, e);
        });
    }

    // ---- Event loop ------------------------------------------------------------------------------

    @Override
    public void runLoop(Runnable onWake) {
        running = true;
        var display = client.display();
        try (Arena arena = Arena.ofConfined()) {
            int nfds = portal == null ? 2 : 3;
            MemorySegment fds = arena.allocate(8L * 3, 4); // struct pollfd { int fd; short events; short revents; }
            MemorySegment wakeBuf = arena.allocate(JAVA_LONG);
            fds.set(JAVA_INT, 0, client.fd());
            fds.set(JAVA_SHORT, 4, (short) LibC.POLLIN);
            fds.set(JAVA_INT, 8, wakeFd);
            fds.set(JAVA_SHORT, 12, (short) LibC.POLLIN);

            if (portal != null) {
                fds.set(JAVA_INT, 16, portal.fd());
                portal.dispatch(); // anything queued during the initial synchronous reads
            }
            runDeferred();
            while (running) {
                while (LibWayland.displayPrepareRead(display) != 0) {
                    if (LibWayland.displayDispatchPending(display) < 0) throw client.protocolError("dispatch");
                    client.rethrowPending();
                    runDeferred();
                }
                LibWayland.displayFlush(display);

                fds.set(JAVA_SHORT, 6, (short) 0);
                fds.set(JAVA_SHORT, 14, (short) 0);
                if (portal != null) {
                    fds.set(JAVA_SHORT, 20, portal.events());
                    fds.set(JAVA_SHORT, 22, (short) 0);
                }
                int n = deferred.isEmpty() ? LibC.poll(fds, nfds, -1) : 0;
                short displayRevents = fds.get(JAVA_SHORT, 6);
                if (n > 0 && (displayRevents & LibC.POLLIN) != 0) {
                    if (LibWayland.displayReadEvents(display) < 0) throw client.protocolError("read");
                } else {
                    LibWayland.displayCancelRead(display);
                }
                if ((displayRevents & (LibC.POLLERR | LibC.POLLHUP)) != 0) {
                    throw new IllegalStateException("Wayland compositor closed the connection");
                }
                if (LibWayland.displayDispatchPending(display) < 0) throw client.protocolError("dispatch");
                client.rethrowPending();
                runDeferred();

                if (portal != null && n > 0 && fds.get(JAVA_SHORT, 22) != 0) {
                    portal.dispatch(); // appearance listeners run here, on the UI thread
                    runDeferred();
                }
                if (n > 0 && (fds.get(JAVA_SHORT, 14) & LibC.POLLIN) != 0) {
                    LibC.read(wakeFd, wakeBuf, 8);
                    onWake.run();
                    runDeferred();
                }
            }
        } finally {
            running = false;
            LibWayland.displayFlush(display);
        }
    }

    private void runDeferred() {
        Runnable r;
        while ((r = deferred.poll()) != null) r.run();
    }

    @Override
    public void wakeUp() {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment one = a.allocate(JAVA_LONG);
            one.set(JAVA_LONG, 0, 1L);
            LibC.write(wakeFd, one, 8);
        }
    }

    @Override
    public void exit() {
        running = false;
        wakeUp();
    }

    @Override
    public void close() {
        for (WaylandWindow w : windows.values().toArray(WaylandWindow[]::new)) w.close();
        if (cursorShapeDevice != null) cursorShapeDevice.request("destroy");
        if (pointer != null && pointer.version() >= 3) pointer.request("release");
        client.flush();
        client.close();
        LibC.close(wakeFd);
        if (portal != null) portal.close();
    }

    // ---- Seat & pointer --------------------------------------------------------------------------

    private void onSeatEvent(WlProxy p, WlMessage ev, Object[] args) {
        if (!ev.name().equals("capabilities")) return;
        int caps = (Integer) args[0];
        boolean hasPointer = (caps & seat.iface().enumValue("capability", "pointer")) != 0;
        if (hasPointer && pointer == null) {
            pointer = seat.request("get_pointer");
            pointer.on(this::onPointerEvent);
            if (cursorShapeManager != null) cursorShapeDevice = cursorShapeManager.request("get_pointer", pointer);
        } else if (!hasPointer && pointer != null) {
            if (cursorShapeDevice != null) { cursorShapeDevice.request("destroy"); cursorShapeDevice = null; }
            if (pointer.version() >= 3) pointer.request("release"); else pointer.destroyLocal();
            pointer = null;
        }
        // Keyboard (xkbcommon) arrives in phase 2.
    }

    private void onPointerEvent(WlProxy p, WlMessage ev, Object[] a) {
        switch (ev.name()) {
            case "enter" -> {
                pointerEnterSerial = (Integer) a[0];
                WlProxy surface = (WlProxy) a[1];
                pointerFocus = surface == null ? null : windows.get(surface.ptr().address());
                pointerX = (Double) a[2];
                pointerY = (Double) a[3];
                if (pointerFocus != null) {
                    pointerRegion = pointerFocus.hitTest(pointerX, pointerY);
                    applyCursor(pointerFocus);
                    post(pointerFocus, new PlatformEvent.MouseEntered(pointerX, pointerY));
                }
            }
            case "leave" -> {
                if (pointerFocus != null) post(pointerFocus, new PlatformEvent.MouseExited());
                pointerFocus = null;
                swallowedButton = -1;
            }
            case "motion" -> {
                pointerX = (Double) a[1];
                pointerY = (Double) a[2];
                if (pointerFocus != null) {
                    HitRegion r = pointerFocus.hitTest(pointerX, pointerY);
                    if (r != pointerRegion) {
                        pointerRegion = r;
                        applyCursor(pointerFocus);
                    }
                    post(pointerFocus, new PlatformEvent.MouseMoved(pointerX, pointerY, 0));
                }
            }
            case "button" -> {
                lastInputSerial = (Integer) a[0];
                int time = (Integer) a[1];
                int code = (Integer) a[2];
                boolean pressed = (Integer) a[3] == 1;
                if (pointerFocus == null) return;
                if (!pressed && code == swallowedButton) {
                    swallowedButton = -1;
                    return;
                }
                if (pressed && handleFrameAction(pointerFocus, code, time)) {
                    swallowedButton = code;
                    return;
                }
                MouseButton b = switch (code) {
                    case BTN_LEFT -> MouseButton.LEFT;
                    case BTN_RIGHT -> MouseButton.RIGHT;
                    case BTN_MIDDLE -> MouseButton.MIDDLE;
                    case 0x113 -> MouseButton.BACK;
                    case 0x114 -> MouseButton.FORWARD;
                    default -> MouseButton.OTHER;
                };
                post(pointerFocus, new PlatformEvent.MouseButtonEvent(pointerX, pointerY, b, pressed, 0));
            }
            case "axis" -> {
                double v = (Double) a[2];
                if ((Integer) a[1] == 0) scrollDY += v; else scrollDX += v;
                scrollPending = true;
            }
            case "axis_value120" -> {
                int v = (Integer) a[1];
                if ((Integer) a[0] == 0) scrollDiscreteY120 += v; else scrollDiscreteX120 += v;
                scrollPending = true;
            }
            case "frame" -> {
                if (scrollPending && pointerFocus != null) {
                    post(pointerFocus, new PlatformEvent.Scroll(pointerX, pointerY, scrollDX, scrollDY,
                            scrollDiscreteX120 / 120, scrollDiscreteY120 / 120, 0));
                }
                scrollPending = false;
                scrollDX = scrollDY = 0;
                scrollDiscreteX120 = scrollDiscreteY120 = 0;
            }
            default -> { /* axis_source, axis_stop, axis_relative_direction: not needed yet */ }
        }
    }

    private static final int BTN_LEFT = 0x110, BTN_RIGHT = 0x111, BTN_MIDDLE = 0x112;

    /**
     * Native window-frame behaviour driven by the toolkit's hit-tester. Returns true if the press was
     * consumed by the window manager (move, resize, maximize toggle, window menu).
     */
    private boolean handleFrameAction(WaylandWindow w, int button, int time) {
        HitRegion r = w.hitTest(pointerX, pointerY);
        if (r.isResize() && button == BTN_LEFT) {
            if (w.state().isAttached() && w.state().maximized()) return false;
            w.beginResize(r.toResizeEdge());
            return true;
        }
        if (r != HitRegion.CAPTION) return false;
        switch (button) {
            case BTN_LEFT -> {
                boolean dbl = w == lastCaptionClickWindow && time - lastCaptionClickTime <= DOUBLE_CLICK_MS;
                if (dbl && w.state().can(WindowAction.MAXIMIZE)) {
                    w.setMaximized(!w.state().maximized());
                    lastCaptionClickWindow = null;
                } else {
                    lastCaptionClickTime = time;
                    lastCaptionClickWindow = w;
                    w.beginMove(); // compositor handles dragging, edge snapping, un-maximize on drag
                }
                return true;
            }
            case BTN_RIGHT -> {
                w.showWindowMenu((int) pointerX, (int) pointerY);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    void cursorChanged(WaylandWindow w) {
        if (w == pointerFocus) applyCursor(w);
    }

    /** Resize regions always show the native resize cursor; elsewhere the window's chosen cursor. */
    private void applyCursor(WaylandWindow w) {
        if (pointer == null) return;
        CursorShape shape = pointerRegion.isResize() ? pointerRegion.resizeCursor() : w.cursor;
        if (shape == CursorShape.HIDDEN) {
            pointer.request("set_cursor", pointerEnterSerial, null, 0, 0);
        } else if (cursorShapeDevice != null) {
            cursorShapeDevice.request("set_shape", pointerEnterSerial,
                    cursorShapeDevice.iface().enumValue("shape", shapeName(shape)));
        }
    }

    private static String shapeName(CursorShape s) {
        return switch (s) {
            case DEFAULT, HIDDEN -> "default";
            case POINTER -> "pointer";
            case TEXT -> "text";
            case CROSSHAIR -> "crosshair";
            case WAIT -> "wait";
            case PROGRESS -> "progress";
            case MOVE -> "move";
            case GRAB -> "grab";
            case GRABBING -> "grabbing";
            case NOT_ALLOWED -> "not_allowed";
            case RESIZE_N -> "n_resize";
            case RESIZE_S -> "s_resize";
            case RESIZE_E -> "e_resize";
            case RESIZE_W -> "w_resize";
            case RESIZE_NE -> "ne_resize";
            case RESIZE_NW -> "nw_resize";
            case RESIZE_SE -> "se_resize";
            case RESIZE_SW -> "sw_resize";
            case RESIZE_COL -> "col_resize";
            case RESIZE_ROW -> "row_resize";
        };
    }
}
