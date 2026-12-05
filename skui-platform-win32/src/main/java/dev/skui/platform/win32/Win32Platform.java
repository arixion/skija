package dev.skui.platform.win32;

import dev.skui.platform.Appearance;
import dev.skui.platform.Cancellable;
import dev.skui.platform.Clipboard;
import dev.skui.platform.NativeWindow;
import dev.skui.platform.Platform;
import dev.skui.platform.PlatformEventListener;
import dev.skui.platform.WindowSpec;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static java.lang.foreign.ValueLayout.*;

/**
 * Win32 backend built purely on FFM. One window class whose procedure is a Java upcall; a hidden message-only
 * window carries wake-ups and timers, so both keep working inside the modal loops Windows runs while the user
 * moves or resizes a window. Rendering is raster (Skia into a DIB, blitted with SetDIBitsToDevice).
 */
public final class Win32Platform implements Platform {

    private static final String CLASS_NAME = "SkuiWindow";
    private static final long TIMER_ID = 1;

    final MemorySegment instance;
    final MemorySegment classNameW;
    private final MemorySegment messageWindow;
    final Map<Long, Win32Window> windows = new HashMap<>();
    /** The window whose CreateWindowExW is in progress: it receives messages before the call returns. */
    private Win32Window creating;

    private final ArrayDeque<Runnable> deferred = new ArrayDeque<>();
    private boolean draining;
    private final PriorityQueue<Timer> timers = new PriorityQueue<>((a, b) -> Long.compare(a.deadline, b.deadline));
    private final AtomicBoolean wakePending = new AtomicBoolean();
    private volatile boolean running;
    private Runnable onWake = () -> {};

    private Appearance appearance;
    private final List<Consumer<Appearance>> appearanceListeners = new CopyOnWriteArrayList<>();

    private final Clipboard clipboard = new Clipboard() {
        @Override public String getText() {
            String s = Win32.clipboardText(messageWindow);
            return s == null ? null : s.replace("\r\n", "\n");
        }
        @Override public void setText(String text) {
            Win32.setClipboardText(messageWindow, text.replace("\r\n", "\n").replace("\n", "\r\n"));
        }
    };

    private static final class Timer implements Cancellable {
        final long deadline;
        final Runnable task;
        boolean cancelled;
        Timer(long deadline, Runnable task) { this.deadline = deadline; this.task = task; }
        @Override public void cancel() { cancelled = true; }
    }

    public Win32Platform() {
        Win32.setPerMonitorDpiAware();
        instance = Win32.moduleHandle();
        classNameW = Win32.wstr(Win32.GLOBAL, CLASS_NAME);

        MemorySegment proc;
        try {
            MethodHandle handle = MethodHandles.lookup().bind(this, "wndProc",
                    MethodType.methodType(long.class, MemorySegment.class, int.class, long.class, long.class));
            proc = Linker.nativeLinker().upcallStub(handle,
                    FunctionDescriptor.of(JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG), Win32.GLOBAL);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }

        MemorySegment wc = Win32.GLOBAL.allocate(80, 8); // WNDCLASSEXW
        wc.set(JAVA_INT, 0, 80);
        wc.set(ADDRESS, 8, proc);
        wc.set(ADDRESS, 24, instance);
        wc.set(ADDRESS, 64, classNameW);
        if (Win32.registerClassEx(wc) == 0) throw new IllegalStateException("RegisterClassExW failed");

        try (Arena a = Arena.ofConfined()) {
            messageWindow = Win32.createWindowEx(0, classNameW, Win32.wstr(a, ""), 0, 0, 0, 0, 0,
                    MemorySegment.ofAddress(-3L), instance); // HWND_MESSAGE
        }
        if (messageWindow.equals(Win32.NULL)) throw new IllegalStateException("CreateWindowExW (message window) failed");
        appearance = readAppearance();
    }

    @Override public String id() { return "win32"; }

    @Override
    public NativeWindow createWindow(WindowSpec spec, PlatformEventListener listener) {
        Win32Window w = new Win32Window(this, spec, listener);
        creating = w;
        try {
            w.create();
        } finally {
            creating = null;
        }
        windows.put(w.hwnd.address(), w);
        return w;
    }

    // ---- window procedure ------------------------------------------------------------------------

    @SuppressWarnings("unused") // upcall target
    private long wndProc(MemorySegment hwnd, int msg, long wp, long lp) {
        // An exception escaping an upcall kills the JVM, so nothing may leave this method.
        try {
            Long r = dispatch(hwnd, msg, wp, lp);
            return r != null ? r : Win32.defWindowProc(hwnd, msg, wp, lp);
        } catch (Throwable t) {
            report(t);
            return 0;
        } finally {
            drain();
        }
    }

    private Long dispatch(MemorySegment hwnd, int msg, long wp, long lp) {
        if (messageWindow == null) return null; // the message window's own creation messages
        if (hwnd.address() == messageWindow.address()) {
            switch (msg) {
                case Win32.WM_APP -> {
                    wakePending.set(false);
                    onWake.run();
                    return 0L;
                }
                case Win32.WM_TIMER -> {
                    runDueTimers();
                    return 0L;
                }
                default -> { return null; }
            }
        }
        Win32Window w = windows.get(hwnd.address());
        if (w == null && creating != null) {
            w = creating;
            w.hwnd = hwnd;
            windows.put(hwnd.address(), w);
        }
        return w == null ? null : w.handle(msg, wp, lp);
    }

    private static void report(Throwable t) {
        Thread th = Thread.currentThread();
        try {
            th.getUncaughtExceptionHandler().uncaughtException(th, t);
        } catch (Throwable ignored) {
            // nothing more we can do inside an upcall
        }
    }

    // ---- loop, deferred work and timers ---------------------------------------------------------

    /** Queues work to run after the current message, outside the window procedure that produced it. */
    void defer(Runnable r) { deferred.add(r); }

    /**
     * Runs deferred work. Only once the loop runs: before that, window procedures fire inside CreateWindowExW and
     * SetWindowPos, and the toolkit's window objects are still under construction.
     */
    private void drain() {
        if (draining || !running) return;
        draining = true;
        try {
            Runnable r;
            while ((r = deferred.poll()) != null) {
                try {
                    r.run();
                } catch (Throwable t) {
                    report(t);
                }
            }
        } finally {
            draining = false;
        }
    }

    @Override
    public void runLoop(Runnable onWake) {
        this.onWake = onWake;
        running = true;
        try (Arena a = Arena.ofConfined()) {
            MemorySegment msg = a.allocate(48, 8); // MSG
            drain();
            while (running) {
                if (Win32.getMessage(msg) <= 0) break; // WM_QUIT or error
                Win32.translateMessage(msg);
                Win32.dispatchMessage(msg);
                drain();
            }
        } finally {
            running = false;
            deferred.clear();
        }
    }

    @Override
    public void wakeUp() {
        if (wakePending.compareAndSet(false, true)) Win32.postMessage(messageWindow, Win32.WM_APP, 0, 0);
    }

    @Override
    public void exit() {
        running = false;
        wakePending.set(false);
        wakeUp();
    }

    @Override
    public Cancellable schedule(long delayMillis, Runnable task) {
        Timer t = new Timer(System.nanoTime() + Math.max(0, delayMillis) * 1_000_000L, task);
        timers.add(t);
        armTimer();
        return t;
    }

    private void runDueTimers() {
        long now = System.nanoTime();
        while (!timers.isEmpty() && timers.peek().deadline <= now) {
            Timer t = timers.poll();
            if (!t.cancelled) {
                try {
                    t.task.run();
                } catch (Throwable e) {
                    report(e);
                }
            }
        }
        armTimer();
    }

    /** One WM_TIMER for the earliest deadline (USER_TIMER_MINIMUM is 10 ms; the system tick ~15.6 ms). */
    private void armTimer() {
        while (!timers.isEmpty() && timers.peek().cancelled) timers.poll();
        if (timers.isEmpty()) {
            Win32.killTimer(messageWindow, TIMER_ID);
            return;
        }
        long ms = Math.max(1, (timers.peek().deadline - System.nanoTime() + 999_999) / 1_000_000);
        Win32.setTimer(messageWindow, TIMER_ID, (int) Math.min(Integer.MAX_VALUE, ms));
    }

    // ---- appearance & clipboard -----------------------------------------------------------------

    @Override public Appearance appearance() { return appearance; }
    @Override public void addAppearanceListener(Consumer<Appearance> l) { appearanceListeners.add(l); }
    @Override public void removeAppearanceListener(Consumer<Appearance> l) { appearanceListeners.remove(l); }

    /** WM_SETTINGCHANGE "ImmersiveColorSet": the user switched light/dark. */
    void settingsChanged() {
        Appearance a = readAppearance();
        if (!a.equals(appearance)) {
            appearance = a;
            appearanceListeners.forEach(l -> l.accept(a));
        }
    }

    // ponytail: light/dark only; accent colour (DwmGetColorizationColor) and high contrast when a theme needs them
    private static Appearance readAppearance() {
        Integer light = Win32.readUserDword("Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "AppsUseLightTheme");
        Appearance.ColorScheme s = light == null ? Appearance.ColorScheme.NO_PREFERENCE
                : light == 0 ? Appearance.ColorScheme.DARK : Appearance.ColorScheme.LIGHT;
        return Appearance.DEFAULT.withColorScheme(s);
    }

    @Override public Clipboard clipboard() { return clipboard; }

    @Override
    public void close() {
        for (Win32Window w : windows.values().toArray(Win32Window[]::new)) w.close();
        Win32.killTimer(messageWindow, TIMER_ID);
        Win32.destroyWindow(messageWindow);
    }
}
