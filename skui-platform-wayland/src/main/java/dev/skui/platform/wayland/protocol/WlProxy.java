package dev.skui.platform.wayland.protocol;

import dev.skui.platform.wayland.ffm.LibWayland;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

import static java.lang.foreign.ValueLayout.*;

/**
 * A client-side Wayland object. Requests are sent by name with Java arguments in wire order,
 * leaving out {@code new_id} slots; a request that creates an object returns the new proxy.
 */
public final class WlProxy {
    private final WlClient client;
    private final MemorySegment ptr;
    private final WlInterface iface;
    private WlEventHandler handler;
    private boolean alive = true;
    private Object userData;

    WlProxy(WlClient client, MemorySegment ptr, WlInterface iface) {
        this.client = client;
        this.ptr = ptr;
        this.iface = iface;
    }

    public MemorySegment ptr() { return ptr; }
    public WlInterface iface() { return iface; }
    public int version() { return LibWayland.proxyGetVersion(ptr); }
    public boolean isAlive() { return alive; }
    public Object userData() { return userData; }
    public WlProxy userData(Object o) { this.userData = o; return this; }

    /** Installs the event handler. May be called once per proxy. */
    public WlProxy on(WlEventHandler h) {
        if (handler != null) throw new IllegalStateException("Handler already set on " + iface.name());
        handler = h;
        int rc = LibWayland.proxyAddDispatcher(ptr, client.dispatcherStub(), MemorySegment.NULL, MemorySegment.NULL);
        if (rc != 0) throw new IllegalStateException("wl_proxy_add_dispatcher failed for " + iface.name());
        return this;
    }

    WlEventHandler handler() { return handler; }

    /**
     * Sends a request. {@code args} are the request's wire arguments in order, skipping typed
     * {@code new_id}s: i/u/h → int, f → double, s → String, o → WlProxy/null, a → byte[].
     */
    public WlProxy request(String name, Object... args) {
        WlMessage msg = iface.request(name);
        WlInterface created = msg.newIdInterface() == null ? null : client.protocols().get(msg.newIdInterface());
        return marshal(msg, created, version(), args);
    }

    /** {@code wl_registry.bind}: binds a global as {@code target} at {@code version}. */
    public WlProxy bind(int globalName, WlInterface target, int version) {
        WlMessage msg = iface.request("bind");
        return marshal(msg, target, version, new Object[]{globalName, target.name(), version});
    }

    /** Destroys the client-side proxy only (for objects the server destroys, e.g. wl_callback). */
    public void destroyLocal() {
        if (!alive) return;
        alive = false;
        client.unregister(this);
        LibWayland.proxyDestroy(ptr);
    }

    private WlProxy marshal(WlMessage msg, WlInterface created, int newVersion, Object[] args) {
        if (!alive) throw new IllegalStateException("Request " + msg.name() + " on destroyed " + iface.name());
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment wire = arena.allocate(8L * Math.max(1, msg.args().size()), 8);
            int ai = 0;
            for (int w = 0; w < msg.args().size(); w++) {
                WlArg spec = msg.args().get(w);
                long off = 8L * w;
                if (spec.type() == 'n') {
                    wire.set(ADDRESS, off, MemorySegment.NULL);
                    // Untyped new_id already consumed its interface name + version as 's','u' args.
                    continue;
                }
                if (ai >= args.length) throw new IllegalArgumentException(iface.name() + "." + msg.name() + ": missing arg " + spec.name());
                Object v = args[ai++];
                switch (spec.type()) {
                    case 'i', 'u', 'h' -> wire.set(JAVA_INT, off, ((Number) v).intValue());
                    case 'f' -> wire.set(JAVA_INT, off, (int) Math.round(((Number) v).doubleValue() * 256.0));
                    case 's' -> wire.set(ADDRESS, off, v == null ? MemorySegment.NULL : arena.allocateFrom((String) v));
                    case 'o' -> wire.set(ADDRESS, off, v == null ? MemorySegment.NULL : ((WlProxy) v).ptr);
                    case 'a' -> {
                        byte[] bytes = (byte[]) v;
                        MemorySegment data = arena.allocate(Math.max(1, bytes.length));
                        MemorySegment.copy(bytes, 0, data, JAVA_BYTE, 0, bytes.length);
                        MemorySegment array = arena.allocate(24, 8); // struct wl_array { size_t size, alloc; void *data; }
                        array.set(JAVA_LONG, 0, bytes.length);
                        array.set(JAVA_LONG, 8, bytes.length);
                        array.set(ADDRESS, 16, data);
                        wire.set(ADDRESS, off, array);
                    }
                    default -> throw new IllegalStateException("Unexpected arg type " + spec.type());
                }
            }
            if (ai != args.length) throw new IllegalArgumentException(iface.name() + "." + msg.name() + ": too many args");

            int flags = msg.destructor() ? LibWayland.WL_MARSHAL_FLAG_DESTROY : 0;
            MemorySegment ifaceStruct = created == null ? MemorySegment.NULL : created.struct();
            MemorySegment result = LibWayland.proxyMarshalArrayFlags(ptr, msg.opcode(), ifaceStruct, newVersion, flags, wire);
            if (msg.destructor()) {
                alive = false;
                client.unregister(this);
            }
            if (created == null) return null;
            if (result.equals(MemorySegment.NULL)) throw new IllegalStateException("Failed to create " + created.name());
            return client.register(result, created);
        }
    }

    @Override public String toString() { return iface.name() + "@" + Long.toHexString(ptr.address()); }
}
