package dev.skui.platform.wayland;

import dev.skui.platform.Platform;
import dev.skui.platform.PlatformProvider;

public final class WaylandPlatformProvider implements PlatformProvider {
    @Override public String id() { return "wayland"; }

    @Override
    public boolean isSupported() {
        String wd = System.getenv("WAYLAND_DISPLAY");
        return System.getProperty("os.name", "").toLowerCase().contains("linux") && wd != null && !wd.isEmpty();
    }

    @Override public int priority() { return 100; }

    @Override public Platform create() { return new WaylandPlatform(); }
}
