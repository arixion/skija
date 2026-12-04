package dev.skui.platform.wayland.ffm;

import dev.skui.platform.linux.ffm.Native;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.*;

/** libxkbcommon: keymaps, key → keysym/UTF-8, modifier state and compose (dead keys). */
public final class LibXkb {
    public static final int KEYMAP_FORMAT_TEXT_V1 = 1;
    public static final int STATE_MODS_EFFECTIVE = 1 << 3;
    public static final int COMPOSE_NOTHING = 0, COMPOSE_COMPOSING = 1, COMPOSE_COMPOSED = 2, COMPOSE_CANCELLED = 3;
    public static final int COMPOSE_FEED_ACCEPTED = 1;

    private static MethodHandle CONTEXT_NEW, KEYMAP_FROM_STRING, KEYMAP_UNREF, STATE_NEW, STATE_UNREF, UPDATE_MASK,
            GET_ONE_SYM, GET_UTF8, MOD_NAME_ACTIVE, KEY_REPEATS, COMPOSE_TABLE_NEW, COMPOSE_STATE_NEW, COMPOSE_FEED,
            COMPOSE_STATUS, COMPOSE_UTF8, COMPOSE_RESET;
    private static boolean loaded;

    private LibXkb() {}

    public static synchronized boolean load() {
        if (loaded) return true;
        SymbolLookup lib;
        try {
            lib = SymbolLookup.libraryLookup("libxkbcommon.so.0", Arena.global());
        } catch (IllegalArgumentException e) {
            return false;
        }
        CONTEXT_NEW = Native.downcall(lib, "xkb_context_new", FunctionDescriptor.of(ADDRESS, JAVA_INT));
        KEYMAP_FROM_STRING = Native.downcall(lib, "xkb_keymap_new_from_string", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT));
        KEYMAP_UNREF = Native.downcall(lib, "xkb_keymap_unref", FunctionDescriptor.ofVoid(ADDRESS));
        STATE_NEW = Native.downcall(lib, "xkb_state_new", FunctionDescriptor.of(ADDRESS, ADDRESS));
        STATE_UNREF = Native.downcall(lib, "xkb_state_unref", FunctionDescriptor.ofVoid(ADDRESS));
        UPDATE_MASK = Native.downcall(lib, "xkb_state_update_mask",
                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT));
        GET_ONE_SYM = Native.downcall(lib, "xkb_state_key_get_one_sym", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
        GET_UTF8 = Native.downcall(lib, "xkb_state_key_get_utf8", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_LONG));
        MOD_NAME_ACTIVE = Native.downcall(lib, "xkb_state_mod_name_is_active", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT));
        KEY_REPEATS = Native.downcall(lib, "xkb_keymap_key_repeats", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
        COMPOSE_TABLE_NEW = Native.downcall(lib, "xkb_compose_table_new_from_locale", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_INT));
        COMPOSE_STATE_NEW = Native.downcall(lib, "xkb_compose_state_new", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT));
        COMPOSE_FEED = Native.downcall(lib, "xkb_compose_state_feed", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
        COMPOSE_STATUS = Native.downcall(lib, "xkb_compose_state_get_status", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        COMPOSE_UTF8 = Native.downcall(lib, "xkb_compose_state_get_utf8", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_LONG));
        COMPOSE_RESET = Native.downcall(lib, "xkb_compose_state_reset", FunctionDescriptor.ofVoid(ADDRESS));
        loaded = true;
        return true;
    }

    public static MemorySegment contextNew() { try { return (MemorySegment) CONTEXT_NEW.invokeExact(0); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static MemorySegment keymapFromString(MemorySegment ctx, MemorySegment str) { try { return (MemorySegment) KEYMAP_FROM_STRING.invokeExact(ctx, str, KEYMAP_FORMAT_TEXT_V1, 0); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static void keymapUnref(MemorySegment k) { try { KEYMAP_UNREF.invokeExact(k); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static MemorySegment stateNew(MemorySegment keymap) { try { return (MemorySegment) STATE_NEW.invokeExact(keymap); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static void stateUnref(MemorySegment s) { try { STATE_UNREF.invokeExact(s); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static void updateMask(MemorySegment s, int dep, int latched, int locked, int group) {
        try { int ignored = (int) UPDATE_MASK.invokeExact(s, dep, latched, locked, 0, 0, group); } catch (Throwable t) { throw Native.rethrow(t); }
    }
    public static int keyGetOneSym(MemorySegment s, int key) { try { return (int) GET_ONE_SYM.invokeExact(s, key); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int keyGetUtf8(MemorySegment s, int key, MemorySegment buf, long size) { try { return (int) GET_UTF8.invokeExact(s, key, buf, size); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static boolean modActive(MemorySegment s, MemorySegment name) { try { return (int) MOD_NAME_ACTIVE.invokeExact(s, name, STATE_MODS_EFFECTIVE) > 0; } catch (Throwable t) { throw Native.rethrow(t); } }
    public static boolean keyRepeats(MemorySegment keymap, int key) { try { return (int) KEY_REPEATS.invokeExact(keymap, key) != 0; } catch (Throwable t) { throw Native.rethrow(t); } }
    public static MemorySegment composeTableNew(MemorySegment ctx, MemorySegment locale) { try { return (MemorySegment) COMPOSE_TABLE_NEW.invokeExact(ctx, locale, 0); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static MemorySegment composeStateNew(MemorySegment table) { try { return (MemorySegment) COMPOSE_STATE_NEW.invokeExact(table, 0); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int composeFeed(MemorySegment s, int sym) { try { return (int) COMPOSE_FEED.invokeExact(s, sym); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int composeStatus(MemorySegment s) { try { return (int) COMPOSE_STATUS.invokeExact(s); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static int composeUtf8(MemorySegment s, MemorySegment buf, long size) { try { return (int) COMPOSE_UTF8.invokeExact(s, buf, size); } catch (Throwable t) { throw Native.rethrow(t); } }
    public static void composeReset(MemorySegment s) { try { COMPOSE_RESET.invokeExact(s); } catch (Throwable t) { throw Native.rethrow(t); } }
}
