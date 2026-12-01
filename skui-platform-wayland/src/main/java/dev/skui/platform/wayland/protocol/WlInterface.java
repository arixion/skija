package dev.skui.platform.wayland.protocol;

import java.lang.foreign.MemorySegment;
import java.util.List;
import java.util.Map;

/**
 * A protocol interface plus its native {@code struct wl_interface}. Built at runtime from protocol XML,
 * replacing the C tables that {@code wayland-scanner} would generate.
 */
public final class WlInterface {
    private final String name;
    private final int version;
    private final List<WlMessage> requests;
    private final List<WlMessage> events;
    private final Map<String, Map<String, Integer>> enums;
    MemorySegment struct;

    WlInterface(String name, int version, List<WlMessage> requests, List<WlMessage> events, Map<String, Map<String, Integer>> enums) {
        this.name = name;
        this.version = version;
        this.requests = requests;
        this.events = events;
        this.enums = enums;
    }

    public String name() { return name; }
    public int version() { return version; }
    public List<WlMessage> requests() { return requests; }
    public List<WlMessage> events() { return events; }
    public MemorySegment struct() { return struct; }

    public WlMessage request(String name) {
        for (WlMessage m : requests) if (m.name().equals(name)) return m;
        throw new IllegalArgumentException(this.name + " has no request '" + name + "'");
    }

    /** Looks up a protocol enum value, e.g. {@code enumValue("shape", "text")}. */
    public int enumValue(String enumName, String entry) {
        Map<String, Integer> e = enums.get(enumName);
        Integer v = e == null ? null : e.get(entry);
        if (v == null) throw new IllegalArgumentException(name + "." + enumName + " has no entry '" + entry + "'");
        return v;
    }

    @Override public String toString() { return name + " v" + version; }
}
