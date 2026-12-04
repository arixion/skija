package dev.skui.platform.headless;

import dev.skui.platform.Appearance;
import dev.skui.platform.Cancellable;
import dev.skui.platform.Clipboard;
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

    private final Clipboard clipboard = Clipboard.inMemory();
    private final java.util.PriorityQueue<long[]> timerQueue = new java.util.PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]) != 0 ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));
    private final java.util.Map<Long, Runnable> timerTasks = new java.util.HashMap<>();
    private long virtualMillis, timerSeq;

    @Override public Clipboard clipboard() { return clipboard; }

    /** Timers run on a virtual clock that tests move forward with {@link #advance(long)}. */
    @Override
    public Cancellable schedule(long delayMillis, Runnable task) {
        long id = ++timerSeq;
        timerQueue.add(new long[]{virtualMillis + Math.max(0, delayMillis), id});
        timerTasks.put(id, task);
        return () -> timerTasks.remove(id);
    }

    /** Advances the virtual clock, running every timer that comes due (including ones they schedule). */
    public void advance(long millis) {
        long target = virtualMillis + millis;
        while (!timerQueue.isEmpty() && timerQueue.peek()[0] <= target) {
            long[] t = timerQueue.poll();
            virtualMillis = t[0];
            Runnable r = timerTasks.remove(t[1]);
            if (r != null) r.run();
        }
        virtualMillis = target;
        for (HeadlessWindow w : List.copyOf(windows)) w.deliverPendingFrame();
    }

    /** Delivers pending frame requests to all windows (renders them). */
    public void flushFrames() {
        for (HeadlessWindow w : List.copyOf(windows)) w.deliverPendingFrame();
    }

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
