package dev.skui.platform.wayland.ffm;

import dev.skui.platform.linux.ffm.Native;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.*;

/**
 * libwayland-client entry points. Only the non-variadic "array" marshalling API is used, so one
 * downcall handle serves every request of every protocol.
 */
public final class LibWayland {
    public static final int WL_MARSHAL_FLAG_DESTROY = 1;

    /** {@code int (*)(const void *impl, void *proxy, uint32_t opcode, const struct wl_message *msg, union wl_argument *args)} */
    public static final FunctionDescriptor DISPATCHER_FN = FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS);

    private static SymbolLookup lib;
    private static MethodHandle CONNECT, DISCONNECT, GET_FD, ROUNDTRIP, FLUSH, PREPARE_READ, CANCEL_READ, READ_EVENTS,
            DISPATCH_PENDING, GET_ERROR, MARSHAL_ARRAY_FLAGS, ADD_DISPATCHER, PROXY_DESTROY, PROXY_GET_VERSION;

    private LibWayland() {}

    /** Loads libwayland-client; returns false if it is not installed. */
    public static synchronized boolean load() {
        if (lib != null) return true;
        try {
            lib = SymbolLookup.libraryLookup("libwayland-client.so.0", Arena.global());
        } catch (IllegalArgumentException e) {
            return false;
        }
        CONNECT = Native.downcall(lib, "wl_display_connect", FunctionDescriptor.of(ADDRESS, ADDRESS));
        DISCONNECT = Native.downcall(lib, "wl_display_disconnect", FunctionDescriptor.ofVoid(ADDRESS));
        GET_FD = Native.downcall(lib, "wl_display_get_fd", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        ROUNDTRIP = Native.downcall(lib, "wl_display_roundtrip", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        FLUSH = Native.downcall(lib, "wl_display_flush", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        PREPARE_READ = Native.downcall(lib, "wl_display_prepare_read", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        CANCEL_READ = Native.downcall(lib, "wl_display_cancel_read", FunctionDescriptor.ofVoid(ADDRESS));
        READ_EVENTS = Native.downcall(lib, "wl_display_read_events", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        DISPATCH_PENDING = Native.downcall(lib, "wl_display_dispatch_pending", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        GET_ERROR = Native.downcall(lib, "wl_display_get_error", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        MARSHAL_ARRAY_FLAGS = Native.downcall(lib, "wl_proxy_marshal_array_flags",
                FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS));
        ADD_DISPATCHER = Native.downcall(lib, "wl_proxy_add_dispatcher", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS));
        PROXY_DESTROY = Native.downcall(lib, "wl_proxy_destroy", FunctionDescriptor.ofVoid(ADDRESS));
        PROXY_GET_VERSION = Native.downcall(lib, "wl_proxy_get_version", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        return true;
    }

    public static MemorySegment displayConnect(MemorySegment name) {
        try { return (MemorySegment) CONNECT.invokeExact(name); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static void displayDisconnect(MemorySegment d) {
        try { DISCONNECT.invokeExact(d); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int displayGetFd(MemorySegment d) {
        try { return (int) GET_FD.invokeExact(d); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int displayRoundtrip(MemorySegment d) {
        try { return (int) ROUNDTRIP.invokeExact(d); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int displayFlush(MemorySegment d) {
        try { return (int) FLUSH.invokeExact(d); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int displayPrepareRead(MemorySegment d) {
        try { return (int) PREPARE_READ.invokeExact(d); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static void displayCancelRead(MemorySegment d) {
        try { CANCEL_READ.invokeExact(d); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int displayReadEvents(MemorySegment d) {
        try { return (int) READ_EVENTS.invokeExact(d); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int displayDispatchPending(MemorySegment d) {
        try { return (int) DISPATCH_PENDING.invokeExact(d); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int displayGetError(MemorySegment d) {
        try { return (int) GET_ERROR.invokeExact(d); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static MemorySegment proxyMarshalArrayFlags(MemorySegment proxy, int opcode, MemorySegment iface, int version, int flags, MemorySegment args) {
        try {
            return (MemorySegment) MARSHAL_ARRAY_FLAGS.invokeExact(proxy, opcode, iface, version, flags, args);
        } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int proxyAddDispatcher(MemorySegment proxy, MemorySegment dispatcher, MemorySegment impl, MemorySegment data) {
        try { return (int) ADD_DISPATCHER.invokeExact(proxy, dispatcher, impl, data); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static void proxyDestroy(MemorySegment proxy) {
        try { PROXY_DESTROY.invokeExact(proxy); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int proxyGetVersion(MemorySegment proxy) {
        try { return (int) PROXY_GET_VERSION.invokeExact(proxy); } catch (Throwable t) { throw Native.rethrow(t); }
    }
}
