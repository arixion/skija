package dev.skui.platform.wayland.protocol;

import dev.skui.platform.wayland.ffm.LibWayland;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.Map;

import static dev.skui.platform.linux.ffm.Native.LINKER;
import static java.lang.foreign.ValueLayout.*;

/**
 * A connection to the compositor. Owns the proxy table and the single native dispatcher that
 * routes every event of every object back into Java.
 */
public final class WlClient implements AutoCloseable {
    private final WlProtocols protocols;
    private final MemorySegment display;
    private final WlProxy displayProxy;
    private final Map<Long, WlProxy> proxies = new HashMap<>();
    private final MemorySegment dispatcherStub;
    private Throwable pendingError;

    private WlClient(WlProtocols protocols, MemorySegment display) {
        this.protocols = protocols;
        this.display = display;
        this.displayProxy = new WlProxy(this, display, protocols.get("wl_display"));
        try {
            MethodHandle mh = MethodHandles.lookup().findVirtual(WlClient.class, "dispatch",
                    MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, int.class, MemorySegment.class, MemorySegment.class));
            dispatcherStub = LINKER.upcallStub(mh.bindTo(this), LibWayland.DISPATCHER_FN, Arena.global());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** Connects to {@code $WAYLAND_DISPLAY}. Returns null if no compositor is reachable. */
    public static WlClient connect(WlProtocols protocols) {
        if (!LibWayland.load()) return null;
        MemorySegment d = LibWayland.displayConnect(MemorySegment.NULL);
        if (d.equals(MemorySegment.NULL)) return null;
        return new WlClient(protocols, d);
    }

    public WlProtocols protocols() { return protocols; }
    public MemorySegment display() { return display; }
    public WlProxy displayProxy() { return displayProxy; }
    public int fd() { return LibWayland.displayGetFd(display); }

    MemorySegment dispatcherStub() { return dispatcherStub; }

    WlProxy register(MemorySegment ptr, WlInterface iface) {
        WlProxy p = new WlProxy(this, ptr, iface);
        proxies.put(ptr.address(), p);
        return p;
    }

    void unregister(WlProxy p) { proxies.remove(p.ptr().address()); }

    /** Blocks until the compositor has processed all requests so far and their events are dispatched. */
    public void roundtrip() {
        if (LibWayland.displayRoundtrip(display) < 0) throw protocolError("roundtrip");
        rethrowPending();
    }

    public void flush() { LibWayland.displayFlush(display); }

    /** Exceptions thrown by handlers are captured (they must not unwind through native code) and rethrown here. */
    public void rethrowPending() {
        Throwable t = pendingError;
        if (t != null) {
            pendingError = null;
            if (t instanceof RuntimeException re) throw re;
            if (t instanceof Error e) throw e;
            throw new RuntimeException(t);
        }
    }

    public IllegalStateException protocolError(String during) {
        return new IllegalStateException("Wayland connection error during " + during + " (errno " + LibWayland.displayGetError(display) + ")");
    }

    /** Native → Java bridge. Runs on the thread calling wl_display_dispatch*. Must never throw. */
    private int dispatch(MemorySegment impl, MemorySegment target, int opcode, MemorySegment msg, MemorySegment args) {
        try {
            WlProxy proxy = proxies.get(target.address());
            if (proxy == null || proxy.handler() == null) return 0;
            WlMessage event = proxy.iface().events().get(opcode);
            MemorySegment wire = args.reinterpret(8L * event.args().size());
            Object[] values = new Object[event.args().size()];
            for (int i = 0; i < values.length; i++) {
                WlArg spec = event.args().get(i);
                long off = 8L * i;
                values[i] = switch (spec.type()) {
                    case 'i', 'u', 'h' -> wire.get(JAVA_INT, off);
                    case 'f' -> wire.get(JAVA_INT, off) / 256.0;
                    case 's' -> {
                        MemorySegment s = wire.get(ADDRESS, off);
                        yield s.equals(MemorySegment.NULL) ? null : s.reinterpret(Long.MAX_VALUE).getString(0);
                    }
                    case 'o' -> {
                        MemorySegment o = wire.get(ADDRESS, off);
                        yield o.equals(MemorySegment.NULL) ? null : proxies.get(o.address());
                    }
                    case 'n' -> {
                        MemorySegment o = wire.get(ADDRESS, off);
                        yield o.equals(MemorySegment.NULL) ? null : register(o, protocols.get(spec.interfaceName()));
                    }
                    case 'a' -> {
                        MemorySegment arr = wire.get(ADDRESS, off).reinterpret(24);
                        long size = arr.get(JAVA_LONG, 0);
                        MemorySegment data = arr.get(ADDRESS, 16).reinterpret(size);
                        yield data.toArray(JAVA_BYTE);
                    }
                    default -> throw new IllegalStateException("Unexpected arg type " + spec.type());
                };
            }
            proxy.handler().onEvent(proxy, event, values);
        } catch (Throwable t) {
            if (pendingError == null) pendingError = t;
            else pendingError.addSuppressed(t);
        }
        return 0;
    }

    @Override
    public void close() {
        proxies.clear();
        LibWayland.displayDisconnect(display);
    }
}
