package dev.skui.platform;

import java.util.List;
import java.util.ServiceLoader;
import java.util.function.Consumer;

/**
 * Entry point to a native windowing backend. Exactly one platform is active per process.
 * The toolkit core talks only to this SPI and never to OS APIs directly.
 */
public interface Platform extends AutoCloseable {

    /** Short id such as {@code "wayland"}, {@code "x11"}, {@code "headless"}. */
    String id();

    NativeWindow createWindow(WindowSpec spec, PlatformEventListener listener);

    /**
     * Runs the native event loop on the calling thread until {@link #exit()} is called.
     * {@code onWake} is invoked on the loop thread after every {@link #wakeUp()}.
     */
    void runLoop(Runnable onWake);

    /** Thread-safe: interrupts a blocked event loop so it runs {@code onWake}. */
    void wakeUp();

    /** Thread-safe: asks the loop to return. */
    void exit();

    /** Current system appearance (colour scheme, accent, contrast). */
    default Appearance appearance() { return Appearance.DEFAULT; }

    /** Notified on the loop thread whenever the system appearance changes (e.g. the user toggles dark mode). */
    default void addAppearanceListener(Consumer<Appearance> listener) {}

    default void removeAppearanceListener(Consumer<Appearance> listener) {}

    /**
     * Runs {@code task} on the loop thread after {@code delayMillis}. Must be called on the loop thread.
     */
    default Cancellable schedule(long delayMillis, Runnable task) {
        throw new UnsupportedOperationException(id() + " does not support timers");
    }

    /** The system clipboard (process-local where the backend has none). */
    default Clipboard clipboard() { return FALLBACK_CLIPBOARD; }

    Clipboard FALLBACK_CLIPBOARD = Clipboard.inMemory();

    /** Monotonic clock in nanoseconds, used for frame timing and animation. */
    default long nanoTime() { return System.nanoTime(); }

    @Override
    void close();

    /**
     * Picks a backend via {@link ServiceLoader}. {@code skui.platform} system property wins;
     * otherwise the first provider reporting {@link PlatformProvider#isSupported()} with the highest priority.
     */
    static Platform load() {
        String forced = System.getProperty("skui.platform");
        List<PlatformProvider> providers = ServiceLoader.load(PlatformProvider.class).stream()
                .map(ServiceLoader.Provider::get)
                .toList();
        if (forced != null) {
            return providers.stream()
                    .filter(p -> p.id().equals(forced))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No platform provider '" + forced + "'"))
                    .create();
        }
        return providers.stream()
                .filter(PlatformProvider::isSupported)
                .max((a, b) -> Integer.compare(a.priority(), b.priority()))
                .orElseThrow(() -> new IllegalStateException("No supported Skui platform on the classpath"))
                .create();
    }
}
