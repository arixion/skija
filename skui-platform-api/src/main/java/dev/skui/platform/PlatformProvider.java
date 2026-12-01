package dev.skui.platform;

/** {@link java.util.ServiceLoader} hook implemented by every backend module. */
public interface PlatformProvider {
    String id();

    /** Whether this backend can run in the current environment (OS, env vars, libraries). */
    boolean isSupported();

    /** Higher wins when several providers are supported. Headless uses 0. */
    int priority();

    Platform create();
}
