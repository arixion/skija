package dev.skui.core;

import dev.skui.platform.Cancellable;
import dev.skui.platform.Clipboard;
import dev.skui.platform.Platform;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Application entry point and the UI thread. Everything that touches components must run on the UI thread:
 * start with {@link #run(Runnable)}, and hop onto it from other threads with {@link #invokeLater(Runnable)}.
 */
public final class Skui {
    private static Platform platform;
    private static Thread uiThread;
    private static final ConcurrentLinkedQueue<Runnable> queue = new ConcurrentLinkedQueue<>();
    private static int openWindows;
    private static boolean exitOnLastWindowClosed = true;

    private Skui() {}

    /** Loads the native platform, runs {@code init} on the UI thread, then the event loop until exit. */
    public static void run(Runnable init) {
        try (Platform p = Platform.load()) {
            init(p);
            init.run();
            if (openWindows > 0 || !exitOnLastWindowClosed) p.runLoop(Skui::drain);
        } finally {
            platform = null;
            uiThread = null;
        }
    }

    /** Uses an existing platform without running its loop (tests, embedding). */
    public static void init(Platform p) {
        platform = p;
        uiThread = Thread.currentThread();
        openWindows = 0;
    }

    public static Platform platform() {
        if (platform == null) throw new IllegalStateException("Skui is not running: call Skui.run(...)");
        return platform;
    }

    public static boolean isUiThread() { return Thread.currentThread() == uiThread; }

    /** Runs {@code r} on the UI thread soon. Safe from any thread. */
    public static void invokeLater(Runnable r) {
        queue.add(r);
        Platform p = platform;
        if (p != null) p.wakeUp();
    }

    /** Runs {@code r} once after {@code millis}. UI thread only. */
    public static Cancellable schedule(long millis, Runnable r) { return platform().schedule(millis, r); }

    /** Runs {@code r} every {@code millis} until cancelled. UI thread only. */
    public static Cancellable every(long millis, Runnable r) {
        Cancellable[] current = new Cancellable[1];
        boolean[] cancelled = new boolean[1];
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (cancelled[0]) return;
            r.run();
            if (!cancelled[0]) current[0] = schedule(millis, tick[0]);
        };
        current[0] = schedule(millis, tick[0]);
        return () -> {
            cancelled[0] = true;
            current[0].cancel();
        };
    }

    public static Clipboard clipboard() { return platform().clipboard(); }

    public static void setExitOnLastWindowClosed(boolean exit) { exitOnLastWindowClosed = exit; }

    public static void exit() {
        if (platform != null) platform.exit();
    }

    static void windowOpened() { openWindows++; }

    static void windowClosed() {
        openWindows--;
        if (openWindows <= 0 && exitOnLastWindowClosed) exit();
    }

    /** Runs queued {@link #invokeLater} tasks now. For tests and embedders that drive the platform themselves. */
    public static void drainPending() {
        if (!isUiThread()) throw new IllegalStateException("drainPending must run on the UI thread");
        drain();
    }

    private static void drain() {
        Runnable r;
        while ((r = queue.poll()) != null) r.run();
    }
}
