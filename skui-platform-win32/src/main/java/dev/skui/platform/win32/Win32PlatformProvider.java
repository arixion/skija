package dev.skui.platform.win32;

import dev.skui.platform.Platform;
import dev.skui.platform.PlatformProvider;

public final class Win32PlatformProvider implements PlatformProvider {
    @Override public String id() { return "win32"; }

    @Override
    public boolean isSupported() {
        return System.getProperty("os.name", "").toLowerCase().startsWith("windows");
    }

    @Override public int priority() { return 100; }

    @Override public Platform create() { return new Win32Platform(); }
}
