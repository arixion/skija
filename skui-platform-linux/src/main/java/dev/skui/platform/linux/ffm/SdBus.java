package dev.skui.platform.linux.ffm;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.*;

/** Minimal libsystemd sd-bus binding: method calls, signal matches and message reading. */
public final class SdBus {
    /** {@code int (*sd_bus_message_handler_t)(sd_bus_message *m, void *userdata, sd_bus_error *ret_error)} */
    public static final FunctionDescriptor HANDLER_FN = FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS);
    /** sizeof(sd_bus_error): { const char *name; const char *message; int _need_free; } */
    public static final long ERROR_SIZE = 24;

    private static MethodHandle OPEN_USER, UNREF, GET_FD, GET_EVENTS, PROCESS, FLUSH, SET_TIMEOUT, CALL_METHOD_SS,
            MATCH_SIGNAL, MSG_UNREF, PEEK_TYPE, ENTER, EXIT, READ_BASIC, SKIP, ERROR_FREE;
    private static boolean loaded;

    private SdBus() {}

    public static synchronized boolean load() {
        if (loaded) return true;
        SymbolLookup lib;
        try {
            lib = SymbolLookup.libraryLookup("libsystemd.so.0", Arena.global());
        } catch (IllegalArgumentException e) {
            return false;
        }
        OPEN_USER = Native.downcall(lib, "sd_bus_open_user", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        UNREF = Native.downcall(lib, "sd_bus_flush_close_unref", FunctionDescriptor.of(ADDRESS, ADDRESS));
        GET_FD = Native.downcall(lib, "sd_bus_get_fd", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        GET_EVENTS = Native.downcall(lib, "sd_bus_get_events", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        PROCESS = Native.downcall(lib, "sd_bus_process", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
        FLUSH = Native.downcall(lib, "sd_bus_flush", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        SET_TIMEOUT = Native.downcall(lib, "sd_bus_set_method_call_timeout", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG));
        // sd_bus_call_method(bus, dest, path, iface, member, error, reply, types, ...) with two string varargs
        CALL_METHOD_SS = Native.downcall(lib, "sd_bus_call_method",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS),
                Linker.Option.firstVariadicArg(8));
        MATCH_SIGNAL = Native.downcall(lib, "sd_bus_match_signal",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS));
        MSG_UNREF = Native.downcall(lib, "sd_bus_message_unref", FunctionDescriptor.of(ADDRESS, ADDRESS));
        PEEK_TYPE = Native.downcall(lib, "sd_bus_message_peek_type", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
        ENTER = Native.downcall(lib, "sd_bus_message_enter_container", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_BYTE, ADDRESS));
        EXIT = Native.downcall(lib, "sd_bus_message_exit_container", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        READ_BASIC = Native.downcall(lib, "sd_bus_message_read_basic", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_BYTE, ADDRESS));
        SKIP = Native.downcall(lib, "sd_bus_message_skip", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
        ERROR_FREE = Native.downcall(lib, "sd_bus_error_free", FunctionDescriptor.ofVoid(ADDRESS));
        loaded = true;
        return true;
    }

    public static int openUser(MemorySegment outBus) { try { return (int) OPEN_USER.invokeExact(outBus); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static void flushCloseUnref(MemorySegment bus) { try { MemorySegment ignored = (MemorySegment) UNREF.invokeExact(bus); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int getFd(MemorySegment bus) { try { return (int) GET_FD.invokeExact(bus); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int getEvents(MemorySegment bus) { try { return (int) GET_EVENTS.invokeExact(bus); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int process(MemorySegment bus) { try { return (int) PROCESS.invokeExact(bus, MemorySegment.NULL); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int flush(MemorySegment bus) { try { return (int) FLUSH.invokeExact(bus); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int setMethodCallTimeout(MemorySegment bus, long usec) { try { return (int) SET_TIMEOUT.invokeExact(bus, usec); } catch (Throwable t) { throw Native.rethrow(t); } }

    public static int callMethodSS(MemorySegment bus, MemorySegment dest, MemorySegment path, MemorySegment iface, MemorySegment member,
                                   MemorySegment error, MemorySegment outReply, MemorySegment types, MemorySegment s1, MemorySegment s2) {
        try {
            return (int) CALL_METHOD_SS.invokeExact(bus, dest, path, iface, member, error, outReply, types, s1, s2);
        } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int matchSignal(MemorySegment bus, MemorySegment outSlot, MemorySegment sender, MemorySegment path,
                                  MemorySegment iface, MemorySegment member, MemorySegment callback, MemorySegment userdata) {
        try {
            return (int) MATCH_SIGNAL.invokeExact(bus, outSlot, sender, path, iface, member, callback, userdata);
        } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static void messageUnref(MemorySegment m) { try { MemorySegment ignored = (MemorySegment) MSG_UNREF.invokeExact(m); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int peekType(MemorySegment m, MemorySegment outType, MemorySegment outContents) { try { return (int) PEEK_TYPE.invokeExact(m, outType, outContents); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int enterContainer(MemorySegment m, byte type, MemorySegment contents) { try { return (int) ENTER.invokeExact(m, type, contents); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int exitContainer(MemorySegment m) { try { return (int) EXIT.invokeExact(m); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int readBasic(MemorySegment m, byte type, MemorySegment out) { try { return (int) READ_BASIC.invokeExact(m, type, out); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int skip(MemorySegment m, MemorySegment types) { try { return (int) SKIP.invokeExact(m, types); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static void errorFree(MemorySegment e) { try { ERROR_FREE.invokeExact(e); } catch (Throwable t) { throw Native.rethrow(t); } }
}
