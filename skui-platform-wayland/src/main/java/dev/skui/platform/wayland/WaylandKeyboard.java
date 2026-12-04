package dev.skui.platform.wayland;

import dev.skui.platform.Cancellable;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.PlatformEvent.Mods;
import dev.skui.platform.linux.ffm.LibC;
import dev.skui.platform.wayland.ffm.LibXkb;
import dev.skui.platform.wayland.protocol.WlMessage;
import dev.skui.platform.wayland.protocol.WlProxy;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

/**
 * wl_keyboard through xkbcommon: keymap, keysyms, UTF-8 text, modifiers, compose sequences (dead keys)
 * and client-side key repeat driven by the platform's timers.
 */
final class WaylandKeyboard {
    private final WaylandPlatform platform;
    private final WlProxy keyboard;
    private final Arena arena = Arena.ofShared();
    private final MemorySegment ctx;
    private final MemorySegment utf8Buf;
    private final MemorySegment nShift, nCtrl, nAlt, nSuper, nCaps, nNum;
    private MemorySegment keymap = MemorySegment.NULL, state = MemorySegment.NULL, compose = MemorySegment.NULL;

    WaylandWindow focus;
    int mods;
    private int repeatRate = 25, repeatDelay = 600;
    private int repeatKey = -1;
    private Cancellable repeatTimer;

    WaylandKeyboard(WaylandPlatform platform, WlProxy keyboard) {
        this.platform = platform;
        this.keyboard = keyboard;
        this.ctx = LibXkb.contextNew();
        this.utf8Buf = arena.allocate(64);
        nShift = arena.allocateFrom("Shift");
        nCtrl = arena.allocateFrom("Control");
        nAlt = arena.allocateFrom("Mod1");
        nSuper = arena.allocateFrom("Mod4");
        nCaps = arena.allocateFrom("Lock");
        nNum = arena.allocateFrom("Mod2");
        String locale = firstNonEmpty(System.getenv("LC_ALL"), System.getenv("LC_CTYPE"), System.getenv("LANG"), "C");
        MemorySegment table = LibXkb.composeTableNew(ctx, arena.allocateFrom(locale));
        if (!table.equals(MemorySegment.NULL)) compose = LibXkb.composeStateNew(table);
        keyboard.on(this::onEvent);
    }

    private static String firstNonEmpty(String... s) {
        for (String v : s) if (v != null && !v.isEmpty()) return v;
        return "C";
    }

    private void onEvent(WlProxy p, WlMessage ev, Object[] a) {
        switch (ev.name()) {
            case "keymap" -> loadKeymap((Integer) a[0], (Integer) a[1], (Integer) a[2]);
            case "enter" -> {
                platform.lastInputSerial = (Integer) a[0];
                WlProxy surface = (WlProxy) a[1];
                focus = surface == null ? null : platform.windows.get(surface.ptr().address());
                if (focus != null) platform.post(focus, new PlatformEvent.FocusChanged(true));
            }
            case "leave" -> {
                stopRepeat();
                if (focus != null) platform.post(focus, new PlatformEvent.FocusChanged(false));
                focus = null;
            }
            case "key" -> {
                platform.lastInputSerial = (Integer) a[0];
                onKey((Integer) a[2] + 8, (Integer) a[3] == 1);
            }
            case "modifiers" -> {
                if (state.equals(MemorySegment.NULL)) return;
                LibXkb.updateMask(state, (Integer) a[1], (Integer) a[2], (Integer) a[3], (Integer) a[4]);
                int m = 0;
                if (LibXkb.modActive(state, nShift)) m |= Mods.SHIFT;
                if (LibXkb.modActive(state, nCtrl)) m |= Mods.CTRL;
                if (LibXkb.modActive(state, nAlt)) m |= Mods.ALT;
                if (LibXkb.modActive(state, nSuper)) m |= Mods.META;
                if (LibXkb.modActive(state, nCaps)) m |= Mods.CAPS_LOCK;
                if (LibXkb.modActive(state, nNum)) m |= Mods.NUM_LOCK;
                mods = m;
            }
            case "repeat_info" -> {
                repeatRate = (Integer) a[0];
                repeatDelay = (Integer) a[1];
            }
            default -> {}
        }
    }

    private void loadKeymap(int format, int fd, int size) {
        try {
            if (format != 1) return; // xkb_v1 only
            MemorySegment map = LibC.mmap(MemorySegment.NULL, size, LibC.PROT_READ, LibC.MAP_PRIVATE, fd, 0);
            if (map.address() == LibC.MAP_FAILED.address()) return;
            try {
                MemorySegment km = LibXkb.keymapFromString(ctx, map.reinterpret(size));
                if (km.equals(MemorySegment.NULL)) return;
                if (!state.equals(MemorySegment.NULL)) LibXkb.stateUnref(state);
                if (!keymap.equals(MemorySegment.NULL)) LibXkb.keymapUnref(keymap);
                keymap = km;
                state = LibXkb.stateNew(km);
            } finally {
                LibC.munmap(map, size);
            }
        } finally {
            LibC.close(fd);
        }
    }

    private void onKey(int code, boolean pressed) {
        if (state.equals(MemorySegment.NULL) || focus == null) return;
        int sym = LibXkb.keyGetOneSym(state, code);
        if (pressed) {
            emit(code, sym, false);
            stopRepeat();
            if (repeatRate > 0 && LibXkb.keyRepeats(keymap, code)) {
                repeatKey = code;
                repeatTimer = platform.schedule(repeatDelay, () -> repeat(code, sym));
            }
        } else {
            if (code == repeatKey) stopRepeat();
            platform.post(focus, new PlatformEvent.Key(code, sym, false, false, mods));
        }
    }

    private void repeat(int code, int sym) {
        if (focus == null || code != repeatKey) return;
        emit(code, sym, true);
        repeatTimer = platform.schedule(Math.max(1, 1000 / repeatRate), () -> repeat(code, sym));
    }

    private void emit(int code, int sym, boolean repeat) {
        WaylandWindow w = focus;
        platform.post(w, new PlatformEvent.Key(code, sym, true, repeat, mods));
        String text = textFor(code, sym, repeat);
        if (text != null) platform.post(w, new PlatformEvent.TextInput(text));
    }

    private String textFor(int code, int sym, boolean repeat) {
        if ((mods & (Mods.CTRL | Mods.ALT | Mods.META)) != 0) return null; // shortcuts, not text
        if (!repeat && !compose.equals(MemorySegment.NULL)
                && LibXkb.composeFeed(compose, sym) == LibXkb.COMPOSE_FEED_ACCEPTED) {
            switch (LibXkb.composeStatus(compose)) {
                case LibXkb.COMPOSE_COMPOSING -> { return null; }
                case LibXkb.COMPOSE_CANCELLED -> { LibXkb.composeReset(compose); return null; }
                case LibXkb.COMPOSE_COMPOSED -> {
                    int n = LibXkb.composeUtf8(compose, utf8Buf, utf8Buf.byteSize());
                    LibXkb.composeReset(compose);
                    return n > 0 ? printable(utf8Buf.getString(0)) : null;
                }
                default -> { /* NOTHING: plain key */ }
            }
        }
        int n = LibXkb.keyGetUtf8(state, code, utf8Buf, utf8Buf.byteSize());
        return n > 0 ? printable(utf8Buf.getString(0)) : null;
    }

    private static String printable(String s) {
        if (s.isEmpty()) return null;
        int c = s.codePointAt(0);
        return c < 0x20 || c == 0x7f ? null : s;
    }

    private void stopRepeat() {
        if (repeatTimer != null) repeatTimer.cancel();
        repeatTimer = null;
        repeatKey = -1;
    }

    void release() {
        stopRepeat();
        if (keyboard.version() >= 3) keyboard.request("release"); else keyboard.destroyLocal();
    }
}
