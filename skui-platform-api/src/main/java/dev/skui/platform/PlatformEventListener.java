package dev.skui.platform;

/** Receives native events for one window, always on the platform loop thread. */
@FunctionalInterface
public interface PlatformEventListener {
    void onEvent(NativeWindow window, PlatformEvent event);
}
