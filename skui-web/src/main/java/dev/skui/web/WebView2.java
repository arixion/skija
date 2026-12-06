package dev.skui.web;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * One WebView2 browser (the Edge runtime that Windows ships) as a child window of a Skui window, driven through COM
 * over the Foreign Function &amp; Memory API. Runs on the UI thread, whose message loop delivers WebView2's callbacks.
 *
 * <p>Instead of Microsoft's WebView2Loader.dll this calls the runtime's own entry point,
 * {@code CreateWebViewEnvironmentWithOptionsInternal} in {@code EmbeddedBrowserWebView.dll}, as the open-source
 * loaders do. ponytail: that entry point isn't documented; bundle WebView2Loader.dll if a runtime update breaks it.
 */
final class WebView2 {
    // vtable slots (WebView2.idl)
    private static final int ADD_REF = 1, RELEASE = 2;
    private static final int ENV_CREATE_CONTROLLER = 3;
    private static final int CTL_PUT_IS_VISIBLE = 4, CTL_PUT_BOUNDS = 6, CTL_MOVE_FOCUS = 12, CTL_CLOSE = 24, CTL_GET_CORE = 25;
    private static final int WV_GET_SOURCE = 4, WV_NAVIGATE = 5, WV_NAVIGATE_TO_STRING = 6, WV_ADD_NAVIGATION_STARTING = 7,
            WV_ADD_SOURCE_CHANGED = 11, WV_ADD_HISTORY_CHANGED = 13, WV_ADD_NAVIGATION_COMPLETED = 15, WV_RELOAD = 31,
            WV_GET_CAN_GO_BACK = 38, WV_GET_CAN_GO_FORWARD = 39, WV_GO_BACK = 40, WV_GO_FORWARD = 41, WV_STOP = 43,
            WV_ADD_NEW_WINDOW_REQUESTED = 44, WV_ADD_TITLE_CHANGED = 46, WV_GET_TITLE = 48;
    private static final int ARGS_GET_URI = 3, ARGS_PUT_HANDLED = 6;
    private static final int WV_GET_SETTINGS = 3, SET_GET_DEV_TOOLS = 11, SET_PUT_DEV_TOOLS = 12;

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena GLOBAL = Arena.global();
    private static final StructLayout RECT = MemoryLayout.structLayout(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT);
    private static final Map<FunctionDescriptor, MethodHandle> DOWNCALLS = new HashMap<>();
    private static final FunctionDescriptor COMPLETED = FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS);
    private static final FunctionDescriptor EVENT = FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS);

    private static MethodHandle coTaskMemFree, coInitializeEx;
    private static MemorySegment queryInterface, refCount;

    // the environment (browser process) all views share
    private static MemorySegment environment;
    private static String environmentError;
    private static final List<Runnable> waiting = new ArrayList<>();

    private MemorySegment controller, webview;
    private final Runnable changed;
    private String pendingUrl;
    private int[] bounds;
    private boolean visible = true, closed;

    /** Starts creating a browser in the window {@code hwnd}; {@code changed} runs on each navigation, title or history change. */
    WebView2(long hwnd, Path dataFolder, Runnable changed, Consumer<String> failed) {
        this.changed = changed;
        whenEnvironment(dataFolder, () -> {
            if (closed) return;
            if (environment == null) { failed.accept(environmentError); return; }
            MemorySegment done = completed((self, hr, ctl) -> {
                if (hr < 0 || ctl.equals(MemorySegment.NULL)) { failed.accept(hresult("create the browser", hr)); return; }
                call(ctl, ADD_REF);
                controller = ctl;
                if (closed) { close(); return; }
                webview = getPointer(controller, CTL_GET_CORE);
                withSettings(s -> call(s, SET_PUT_DEV_TOOLS, 0)); // no Inspect, F12 or Ctrl+Shift+I
                listen();
                if (bounds != null) setBounds(bounds[0], bounds[1], bounds[2], bounds[3]);
                setVisible(visible);
                if (pendingUrl != null) navigate(pendingUrl);
                changed.run();
            });
            int hr = call(environment, ENV_CREATE_CONTROLLER, MemorySegment.ofAddress(hwnd), done);
            if (hr < 0) failed.accept(hresult("create the browser", hr));
        });
    }

    private void listen() {
        MemorySegment refresh = event((self, sender, args) -> changed.run());
        try (Arena a = Arena.ofConfined()) {
            MemorySegment token = a.allocate(JAVA_LONG);
            for (int slot : new int[]{WV_ADD_NAVIGATION_STARTING, WV_ADD_SOURCE_CHANGED, WV_ADD_HISTORY_CHANGED,
                    WV_ADD_NAVIGATION_COMPLETED, WV_ADD_TITLE_CHANGED}) call(webview, slot, refresh, token);
            // a link that opens a new window (target="_blank", window.open) opens here instead
            call(webview, WV_ADD_NEW_WINDOW_REQUESTED, event((self, sender, args) -> {
                String uri = getString(args, ARGS_GET_URI);
                call(args, ARGS_PUT_HANDLED, 1);
                navigate(uri);
            }), token);
        }
    }

    // ---- the browser ------------------------------------------------------------------------------

    boolean isReady() { return webview != null; }

    /** Whether the page offers the developer tools (Inspect); off in Skui. */
    boolean devToolsEnabled() {
        boolean[] on = {false};
        withSettings(s -> on[0] = getInt(s, SET_GET_DEV_TOOLS) != 0);
        return on[0];
    }

    private void withSettings(java.util.function.Consumer<MemorySegment> use) {
        MemorySegment s = getPointer(webview, WV_GET_SETTINGS);
        try { use.accept(s); } finally { call(s, RELEASE); }
    }

    void navigate(String url) {
        if (webview == null) { pendingUrl = url; return; }
        try (Arena a = Arena.ofConfined()) { call(webview, WV_NAVIGATE, a.allocateFrom(url, StandardCharsets.UTF_16LE)); }
    }

    void navigateToString(String html) {
        try (Arena a = Arena.ofConfined()) { call(webview, WV_NAVIGATE_TO_STRING, a.allocateFrom(html, StandardCharsets.UTF_16LE)); }
    }

    String url() { return webview == null ? (pendingUrl == null ? "" : pendingUrl) : getString(webview, WV_GET_SOURCE); }

    String title() { return webview == null ? "" : getString(webview, WV_GET_TITLE); }

    boolean canGoBack() { return webview != null && getInt(webview, WV_GET_CAN_GO_BACK) != 0; }

    boolean canGoForward() { return webview != null && getInt(webview, WV_GET_CAN_GO_FORWARD) != 0; }

    void goBack() { if (webview != null) call(webview, WV_GO_BACK); }

    void goForward() { if (webview != null) call(webview, WV_GO_FORWARD); }

    void reload() { if (webview != null) call(webview, WV_RELOAD); }

    void stop() { if (webview != null) call(webview, WV_STOP); }

    /** Places the browser in its window, in device pixels. */
    void setBounds(int x, int y, int w, int h) {
        bounds = new int[]{x, y, w, h};
        if (controller == null) return;
        try (Arena a = Arena.ofConfined()) {
            MemorySegment r = a.allocate(RECT);
            r.setAtIndex(JAVA_INT, 0, x);
            r.setAtIndex(JAVA_INT, 1, y);
            r.setAtIndex(JAVA_INT, 2, x + w);
            r.setAtIndex(JAVA_INT, 3, y + h);
            call(controller, CTL_PUT_BOUNDS, FunctionDescriptor.of(JAVA_INT, ADDRESS, RECT), r);
        }
    }

    void setVisible(boolean v) {
        visible = v;
        if (controller != null) call(controller, CTL_PUT_IS_VISIBLE, v ? 1 : 0);
    }

    /** Puts the keyboard in the page. */
    void focus() { if (controller != null) call(controller, CTL_MOVE_FOCUS, 0); }

    void close() {
        closed = true;
        if (controller == null) return;
        call(controller, CTL_CLOSE);
        if (webview != null) call(webview, RELEASE);
        call(controller, RELEASE);
        controller = webview = null;
    }

    // ---- the environment --------------------------------------------------------------------------

    private static void whenEnvironment(Path dataFolder, Runnable r) {
        if (environment != null || environmentError != null) { r.run(); return; }
        waiting.add(r);
        if (waiting.size() > 1) return; // already being created
        try {
            init();
            int hr = (int) coInitializeEx.invokeExact(MemorySegment.NULL, 2); // COINIT_APARTMENTTHREADED
            if (hr < 0) throw new IOException(hresult("start COM", hr));
            Path dll = runtime();
            MemorySegment fn = SymbolLookup.libraryLookup(dll, GLOBAL).find("CreateWebViewEnvironmentWithOptionsInternal")
                    .orElseThrow(() -> new IOException("This WebView2 runtime has no entry point Skui knows: " + dll));
            MethodHandle create = LINKER.downcallHandle(fn, FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
            Files.createDirectories(dataFolder);
            MemorySegment done = completed((self, err, env) -> {
                if (err < 0 || env.equals(MemorySegment.NULL)) environmentError = hresult("start the browser", err);
                else { call(env, ADD_REF); environment = env; }
                List<Runnable> all = List.copyOf(waiting);
                waiting.clear();
                all.forEach(Runnable::run);
            });
            hr = (int) create.invokeExact(1, 0, GLOBAL.allocateFrom(dataFolder.toString(), StandardCharsets.UTF_16LE), MemorySegment.NULL, done);
            if (hr < 0) throw new IOException(hresult("start the browser", hr));
        } catch (Throwable t) {
            environmentError = t.getMessage() == null ? t.toString() : t.getMessage();
            List<Runnable> all = List.copyOf(waiting);
            waiting.clear();
            all.forEach(Runnable::run);
        }
    }

    /** The newest installed runtime's EmbeddedBrowserWebView.dll (machine-wide, then per user). */
    static Path runtime() throws IOException {
        String arch = System.getProperty("os.arch").contains("aarch64") ? "arm64" : "x64";
        List<Path> roots = new ArrayList<>();
        String pf86 = System.getenv("ProgramFiles(x86)"), local = System.getenv("LOCALAPPDATA");
        if (pf86 != null) roots.add(Path.of(pf86, "Microsoft", "EdgeWebView", "Application"));
        if (local != null) roots.add(Path.of(local, "Microsoft", "EdgeWebView", "Application"));
        for (Path root : roots) {
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> s = Files.list(root)) {
                Path best = s.filter(p -> p.getFileName().toString().matches("\\d+(\\.\\d+)*"))
                        .map(p -> p.resolve("EBWebView").resolve(arch).resolve("EmbeddedBrowserWebView.dll"))
                        .filter(Files::isRegularFile)
                        .max(Comparator.comparing(p -> version(p.getParent().getParent().getParent()), Arrays::compare))
                        .orElse(null);
                if (best != null) return best;
            }
        }
        throw new IOException("The Microsoft Edge WebView2 Runtime isn't installed");
    }

    private static int[] version(Path dir) {
        return Arrays.stream(dir.getFileName().toString().split("\\.")).mapToInt(Integer::parseInt).toArray();
    }

    // ---- COM over FFM -----------------------------------------------------------------------------

    private static synchronized void init() throws Exception {
        if (queryInterface != null) return;
        SymbolLookup ole = SymbolLookup.libraryLookup("ole32", GLOBAL);
        coTaskMemFree = LINKER.downcallHandle(ole.find("CoTaskMemFree").orElseThrow(), FunctionDescriptor.ofVoid(ADDRESS));
        coInitializeEx = LINKER.downcallHandle(ole.find("CoInitializeEx").orElseThrow(), FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
        MethodHandles.Lookup l = MethodHandles.lookup();
        queryInterface = LINKER.upcallStub(l.findStatic(WebView2.class, "queryInterface",
                MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class)),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS), GLOBAL);
        refCount = LINKER.upcallStub(l.findStatic(WebView2.class, "refCount", MethodType.methodType(int.class, MemorySegment.class)),
                FunctionDescriptor.of(JAVA_INT, ADDRESS), GLOBAL);
    }

    /** Our handler objects answer to every interface: each one is only ever asked for the one it was made for. */
    private static int queryInterface(MemorySegment self, MemorySegment iid, MemorySegment out) {
        out.reinterpret(ADDRESS.byteSize()).set(ADDRESS, 0, self);
        return 0;
    }

    /** ponytail: handlers live as long as the process (a few hundred bytes per browser), so no counting. */
    private static int refCount(MemorySegment self) { return 1; }

    /** {@code Invoke(this, HRESULT, result)} of a "completed" handler. */
    @FunctionalInterface
    interface Completed { void invoke(MemorySegment self, int hr, MemorySegment result); }

    /** {@code Invoke(this, sender, args)} of an event handler. */
    @FunctionalInterface
    interface Event { void invoke(MemorySegment self, MemorySegment sender, MemorySegment args); }

    private static MemorySegment completed(Completed c) {
        return object(COMPLETED, handle("completed", Completed.class, int.class).bindTo(c));
    }

    private static MemorySegment event(Event e) {
        return object(EVENT, handle("event", Event.class, MemorySegment.class).bindTo(e));
    }

    private static MethodHandle handle(String name, Class<?> type, Class<?> a) {
        try {
            return MethodHandles.lookup().findStatic(WebView2.class, name,
                    MethodType.methodType(int.class, type, MemorySegment.class, a, MemorySegment.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int completed(Completed c, MemorySegment self, int hr, MemorySegment result) {
        try { c.invoke(self, hr, result); } catch (Throwable t) { report(t); }
        return 0;
    }

    private static int event(Event e, MemorySegment self, MemorySegment sender, MemorySegment args) {
        try { e.invoke(self, sender, args); } catch (Throwable t) { report(t); }
        return 0;
    }

    /** An exception must not cross back into native code. */
    private static void report(Throwable t) {
        Thread.currentThread().getUncaughtExceptionHandler().uncaughtException(Thread.currentThread(), t);
    }

    /** A COM object whose only method past IUnknown is {@code Invoke}. */
    private static MemorySegment object(FunctionDescriptor fd, MethodHandle invoke) {
        MemorySegment vtbl = GLOBAL.allocate(ADDRESS, 4);
        vtbl.setAtIndex(ADDRESS, 0, queryInterface);
        vtbl.setAtIndex(ADDRESS, 1, refCount);
        vtbl.setAtIndex(ADDRESS, 2, refCount);
        vtbl.setAtIndex(ADDRESS, 3, LINKER.upcallStub(invoke, fd, GLOBAL));
        MemorySegment obj = GLOBAL.allocate(ADDRESS);
        obj.set(ADDRESS, 0, vtbl);
        return obj;
    }

    /** Calls method {@code slot} of a COM object; the descriptor is built from the arguments' types. */
    private static int call(MemorySegment obj, int slot, Object... args) {
        MemoryLayout[] layouts = new MemoryLayout[args.length + 1];
        layouts[0] = ADDRESS;
        for (int i = 0; i < args.length; i++) {
            layouts[i + 1] = args[i] instanceof MemorySegment ? ADDRESS : args[i] instanceof Long ? JAVA_LONG
                    : args[i] instanceof Double ? JAVA_DOUBLE : JAVA_INT;
        }
        return call(obj, slot, FunctionDescriptor.of(JAVA_INT, layouts), args);
    }

    private static int call(MemorySegment obj, int slot, FunctionDescriptor fd, Object... args) {
        MemorySegment fn = obj.reinterpret(ADDRESS.byteSize()).get(ADDRESS, 0)
                .reinterpret(ADDRESS.byteSize() * (slot + 1)).getAtIndex(ADDRESS, slot);
        MethodHandle h;
        synchronized (DOWNCALLS) { h = DOWNCALLS.computeIfAbsent(fd, LINKER::downcallHandle); }
        Object[] all = new Object[args.length + 2];
        all[0] = fn;
        all[1] = obj;
        System.arraycopy(args, 0, all, 2, args.length);
        try {
            return (int) h.invokeWithArguments(all);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    private static MemorySegment getPointer(MemorySegment obj, int slot) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment out = a.allocate(ADDRESS);
            int hr = call(obj, slot, out);
            if (hr < 0) throw new IllegalStateException(hresult("read the browser", hr));
            return out.get(ADDRESS, 0);
        }
    }

    private static int getInt(MemorySegment obj, int slot) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment out = a.allocate(JAVA_INT);
            return call(obj, slot, out) < 0 ? 0 : out.get(JAVA_INT, 0);
        }
    }

    /** A string the browser allocated, freed after reading. */
    private static String getString(MemorySegment obj, int slot) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment out = a.allocate(ADDRESS);
            if (call(obj, slot, out) < 0) return "";
            MemorySegment s = out.get(ADDRESS, 0);
            if (s.equals(MemorySegment.NULL)) return "";
            String r = s.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE);
            coTaskMemFree.invokeExact(s);
            return r;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    private static String hresult(String what, int hr) { return String.format("Couldn't %s (0x%08X)", what, hr); }
}
