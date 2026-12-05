package dev.skui.platform.linux.portal;

import dev.skui.platform.Appearance;
import dev.skui.platform.Appearance.ColorScheme;
import dev.skui.platform.linux.PollSource;
import dev.skui.platform.linux.ffm.LibC;
import dev.skui.platform.linux.ffm.Native;
import dev.skui.platform.linux.ffm.SdBus;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static java.lang.foreign.ValueLayout.*;

/**
 * Reads {@code org.freedesktop.appearance} (color-scheme, accent-color, contrast) from the XDG Desktop
 * Portal Settings interface and follows live {@code SettingChanged} signals. This is what GNOME, KDE,
 * and other desktops expose to apps regardless of toolkit.
 */
public final class PortalAppearance implements PollSource, AutoCloseable {

    private static final String DEST = "org.freedesktop.portal.Desktop";
    private static final String PATH = "/org/freedesktop/portal/desktop";
    private static final String IFACE = "org.freedesktop.portal.Settings";
    private static final String NAMESPACE = "org.freedesktop.appearance";

    private final MemorySegment bus;
    private final Arena arena = Arena.ofShared();
    private Appearance appearance;
    private Consumer<Appearance> listener = a -> {};

    private PortalAppearance(MemorySegment bus) {
        this.bus = bus;
        SdBus.setMethodCallTimeout(bus, 1_000_000); // 1s: never stall startup if the portal is unhealthy
        Appearance a = Appearance.DEFAULT;
        Object scheme = read("color-scheme");
        if (scheme instanceof Integer i) a = a.withColorScheme(scheme(i));
        Object accent = read("accent-color");
        a = a.withAccentColor(accent(accent));
        Object contrast = read("contrast");
        if (contrast instanceof Integer i) a = a.withHighContrast(i == 1);
        this.appearance = a;
        subscribe();
    }

    /** Connects to the session bus; returns null where D-Bus or libsystemd is unavailable. */
    public static PortalAppearance open() {
        if (!SdBus.load()) return null;
        try (Arena a = Arena.ofConfined()) {
            MemorySegment out = a.allocate(ADDRESS);
            if (SdBus.openUser(out) < 0) return null;
            return new PortalAppearance(out.get(ADDRESS, 0));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public Appearance appearance() { return appearance; }

    public void setListener(Consumer<Appearance> l) { this.listener = l; }

    // ---- PollSource ------------------------------------------------------------------------------

    @Override public int fd() { return SdBus.getFd(bus); }

    @Override public short events() {
        int e = SdBus.getEvents(bus);
        return (short) (e < 0 ? LibC.POLLIN : e);
    }

    @Override
    public void dispatch() {
        while (SdBus.process(bus) > 0) { /* drain; signal callbacks run in here */ }
        SdBus.flush(bus);
    }

    @Override
    public void close() {
        SdBus.flushCloseUnref(bus);
        arena.close();
    }

    // ---- reading ---------------------------------------------------------------------------------

    private Object read(String key) {
        Object v = call("ReadOne", key);
        return v != null ? v : call("Read", key); // portals older than v2 only have Read (nested variant)
    }

    private Object call(String method, String key) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment error = a.allocate(SdBus.ERROR_SIZE, 8);
            MemorySegment reply = a.allocate(ADDRESS);
            int rc = SdBus.callMethodSS(bus, a.allocateFrom(DEST), a.allocateFrom(PATH), a.allocateFrom(IFACE),
                    a.allocateFrom(method), error, reply, a.allocateFrom("ss"), a.allocateFrom(NAMESPACE), a.allocateFrom(key));
            SdBus.errorFree(error);
            if (rc < 0) return null;
            MemorySegment m = reply.get(ADDRESS, 0);
            try {
                return readValue(m, a);
            } finally {
                SdBus.messageUnref(m);
            }
        }
    }

    /** Reads the next value generically: variants are unwrapped, structs become lists, arrays are skipped. */
    private static Object readValue(MemorySegment m, Arena a) {
        MemorySegment type = a.allocate(JAVA_BYTE);
        MemorySegment contents = a.allocate(ADDRESS);
        if (SdBus.peekType(m, type, contents) <= 0) return null;
        byte t = type.get(JAVA_BYTE, 0);
        MemorySegment c = contents.get(ADDRESS, 0);
        switch (t) {
            case 'v', 'r' -> {
                if (SdBus.enterContainer(m, t, c) < 0) return null;
                Object result;
                if (t == 'v') {
                    result = readValue(m, a);
                } else {
                    List<Object> fields = new ArrayList<>();
                    Object f;
                    while ((f = readValue(m, a)) != null) fields.add(f);
                    result = fields;
                }
                SdBus.exitContainer(m);
                return result;
            }
            case 'u', 'i', 'b' -> {
                MemorySegment out = a.allocate(JAVA_INT);
                SdBus.readBasic(m, t, out);
                return t == 'b' ? (Object) (out.get(JAVA_INT, 0) != 0) : (Object) out.get(JAVA_INT, 0);
            }
            case 'd' -> {
                MemorySegment out = a.allocate(JAVA_DOUBLE);
                SdBus.readBasic(m, t, out);
                return out.get(JAVA_DOUBLE, 0);
            }
            case 's', 'o', 'g' -> {
                MemorySegment out = a.allocate(ADDRESS);
                SdBus.readBasic(m, t, out);
                return out.get(ADDRESS, 0).reinterpret(Long.MAX_VALUE).getString(0);
            }
            default -> {
                SdBus.skip(m, MemorySegment.NULL); // arrays, dicts, other numerics: not needed
                return Boolean.FALSE;
            }
        }
    }

    // ---- live updates ----------------------------------------------------------------------------

    private void subscribe() {
        try {
            MethodHandle mh = MethodHandles.lookup().findVirtual(PortalAppearance.class, "onSignal",
                    MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class));
            MemorySegment stub = Native.LINKER.upcallStub(mh.bindTo(this), SdBus.HANDLER_FN, arena);
            SdBus.matchSignal(bus, MemorySegment.NULL, arena.allocateFrom(DEST), arena.allocateFrom(PATH),
                    arena.allocateFrom(IFACE), arena.allocateFrom("SettingChanged"), stub, MemorySegment.NULL);
            SdBus.flush(bus);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** SettingChanged(s namespace, s key, v value). Runs inside sd_bus_process on the loop thread; must not throw. */
    private int onSignal(MemorySegment m, MemorySegment userdata, MemorySegment err) {
        try (Arena a = Arena.ofConfined()) {
            Object ns = readValue(m, a), key = readValue(m, a), value = readValue(m, a);
            if (!NAMESPACE.equals(ns)) return 0;
            Appearance next = switch (String.valueOf(key)) {
                case "color-scheme" -> value instanceof Integer i ? appearance.withColorScheme(scheme(i)) : appearance;
                case "accent-color" -> appearance.withAccentColor(accent(value));
                case "contrast" -> value instanceof Integer i ? appearance.withHighContrast(i == 1) : appearance;
                default -> appearance;
            };
            if (!next.equals(appearance)) {
                appearance = next;
                listener.accept(next);
            }
        } catch (Throwable t) {
            System.err.println("[skui] appearance update failed: " + t);
        }
        return 0;
    }

    static ColorScheme scheme(int v) {
        return switch (v) {
            case 1 -> ColorScheme.DARK;
            case 2 -> ColorScheme.LIGHT;
            default -> ColorScheme.NO_PREFERENCE;
        };
    }

    /** (ddd) in [0,1] → opaque ARGB; out-of-range means "unset" per the portal spec. */
    static int accent(Object v) {
        if (!(v instanceof List<?> l) || l.size() != 3) return 0;
        int argb = 0xFF000000;
        for (int i = 0; i < 3; i++) {
            if (!(l.get(i) instanceof Double d) || d < 0 || d > 1) return 0;
            argb |= (int) Math.round(d * 255) << (16 - 8 * i);
        }
        return argb;
    }
}
