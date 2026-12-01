package dev.skui.platform.headless;

import dev.skui.platform.Platform;
import dev.skui.platform.PlatformProvider;

public final class HeadlessPlatformProvider implements PlatformProvider {
    @Override public String id() { return "headless"; }
    @Override public boolean isSupported() { return true; }
    @Override public int priority() { return 0; }
    @Override public Platform create() { return new HeadlessPlatform(); }
}
