package dev.skui.platform.headless;

import dev.skui.platform.Appearance;
import dev.skui.platform.NativeWindow;
import dev.skui.platform.Platform;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.PlatformEventListener;
import dev.skui.platform.WindowSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Offscreen backend: windows are plain memory buffers. Used by tests, golden images and CI.
 * Tests inject input with {@link HeadlessWindow#dispatch(PlatformEvent)}.
 */
public final class HeadlessPlatform implements Platform {

    private final LinkedBlockingQueue<Runnable> wakeups = new LinkedBlockingQueue<>();
    private final List<HeadlessWindow> windows = new ArrayList<>();
    private volatile boolean running;
    private Appearance appearance = Appearance.DEFAULT;
    private final List<Consumer<Appearance>> appearanceListeners = new CopyOnWriteArrayList<>();

    @Override public Appearance appearance() { return appearance; }
    @Override public void addAppearanceListener(Consumer<Appearance> l) { appearanceListeners.add(l); }
    @Override public void removeAppearanceListener(Consumer<Appearance> l) { appearanceListeners.remove(l); }

    /** Simulates the user changing system appearance (dark mode, accent colour…). */
    public void setAppearance(Appearance a) {
        this.appearance = a;
        appearanceListeners.forEach(l -> l.accept(a));
    }

    @Override public String id() { return "headless"; }

    @Override
    public HeadlessWindow createWindow(WindowSpec spec, PlatformEventListener listener) {
        HeadlessWindow w = new HeadlessWindow(spec, listener, 1f);
        windows.add(w);
        return w;
    }

    /** Creates a window with an explicit scale factor, for HiDPI tests. */
    public HeadlessWindow createWindow(WindowSpec spec, PlatformEventListener listener, float scale) {
        HeadlessWindow w = new HeadlessWindow(spec, listener, scale);
        windows.add(w);
        return w;
    }

    @Override
    public void runLoop(Runnable onWake) {
        running = true;
        try {
            while (running) {
                Runnable r = wakeups.take();
                r.run();
                onWake.run();
                for (HeadlessWindow w : List.copyOf(windows)) w.deliverPendingFrame();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            running = false;
        }
    }

    @Override public void wakeUp() { wakeups.add(() -> {}); }

    @Override public void exit() { running = false; wakeups.add(() -> {}); }

    @Override
    public void close() {
        windows.forEach(HeadlessWindow::close);
        windows.clear();
    }
}
