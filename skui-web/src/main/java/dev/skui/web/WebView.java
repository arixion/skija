package dev.skui.web;

import dev.skui.core.Component;
import dev.skui.core.RootPane;
import dev.skui.core.Skui;
import dev.skui.core.Window;
import dev.skui.core.window.FrameWindow;
import dev.skui.platform.Cancellable;
import dev.skui.platform.NativeWindow;
import dev.skui.render.Graphics;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A web browser: the system's web view in a native child window that follows this component's bounds. Windows
 * uses WebView2 (the Edge runtime Windows ships); other platforms show a note for now.
 *
 * <p>The page is a native window above Skui's drawing, so Skui popups that overlap it are hidden under it, and keys
 * typed in the page don't reach Skui shortcuts. Clicking anywhere in Skui takes the keyboard back.
 */
public class WebView extends Component {
    private static Path dataFolder = Path.of(System.getProperty("java.io.tmpdir"), "skui-webview");

    private WebView2 browser;
    private String failure;
    private String pendingUrl;
    private final List<Runnable> listeners = new ArrayList<>();
    private Cancellable follow;
    private int[] lastBounds;
    private boolean lastShowing;

    public WebView() { setFocusable(true); }

    /** Where the browser keeps its profile (cookies, cache). Set before the first web view shows. */
    public static void dataFolder(Path p) { dataFolder = p; }

    /** True where a system web view is available (Windows, for now). */
    public static boolean isSupported() { return System.getProperty("os.name", "").startsWith("Windows"); }

    /** Runs after each navigation, title or history change. */
    public void onChange(Runnable r) { listeners.add(r); }

    public void navigate(String url) {
        if (browser != null) browser.navigate(url); else pendingUrl = url;
    }

    /** Shows {@code html} as the page (no URL). Only once the browser {@link #isReady() is ready}. */
    public void loadHtml(String html) { if (browser != null && browser.isReady()) browser.navigateToString(html); }

    public boolean isReady() { return browser != null && browser.isReady(); }

    /** Whether the page offers the developer tools (right-click Inspect, F12); they are always off. */
    public boolean devToolsEnabled() { return isReady() && browser.devToolsEnabled(); }

    public String url() { return browser != null ? browser.url() : pendingUrl == null ? "" : pendingUrl; }

    public String title() { return browser != null ? browser.title() : ""; }

    public boolean canGoBack() { return browser != null && browser.canGoBack(); }

    public boolean canGoForward() { return browser != null && browser.canGoForward(); }

    public void goBack() { if (browser != null) browser.goBack(); }

    public void goForward() { if (browser != null) browser.goForward(); }

    public void reload() { if (browser != null) browser.reload(); }

    public void stop() { if (browser != null) browser.stop(); }

    /** Why there is no browser (not Windows, no runtime…), or null. */
    public String failure() { return failure; }

    /** Puts the keyboard in the page. */
    @Override
    public void requestFocus() {
        super.requestFocus();
        if (browser != null) browser.focus();
    }

    /** Closes the browser (the window is closing, or the view is going away). */
    public void close() {
        if (follow != null) follow.cancel();
        follow = null;
        if (browser != null) browser.close();
        browser = null;
    }

    private void fireChanged() {
        for (Runnable r : List.copyOf(listeners)) r.run();
        repaint();
    }

    /** Creates the browser the first time this shows in a real window. */
    private void start() {
        if (browser != null || failure != null) return;
        if (!isSupported()) { failure = "The built-in browser needs Windows (WebView2) for now."; return; }
        RootPane root = getRootPane();
        if (root == null || !(root.host() instanceof Window w)) return;
        long hwnd = w.frameWindow().nativeWindow().handle();
        if (hwnd == 0) return; // headless
        browser = new WebView2(hwnd, dataFolder, this::fireChanged, err -> { failure = err; close(); repaint(); });
        if (pendingUrl != null) browser.navigate(pendingUrl);
        pendingUrl = null;
        // ponytail: polls where this is; a layout listener would save the timer
        follow = Skui.every(50, this::follow);
        follow();
    }

    /** Keeps the native window over this component, and hidden while this isn't showing. */
    private void follow() {
        if (browser == null) return;
        boolean showing = isShowing() && getWidth() > 0 && getHeight() > 0 && getRootPane() != null;
        if (showing && getRootPane().host() instanceof Window w) {
            FrameWindow fw = w.frameWindow();
            NativeWindow nw = fw.nativeWindow();
            float s = nw.scale(), u = fw.uiScale();
            int x = Math.round((fw.contentLeft() + rootX() * u) * s), y = Math.round((fw.contentTop() + rootY() * u) * s);
            int[] b = {x, y, Math.round(getWidth() * u * s), Math.round(getHeight() * u * s)};
            if (!java.util.Arrays.equals(b, lastBounds)) {
                browser.setBounds(b[0], b[1], b[2], b[3]);
                lastBounds = b;
            }
        }
        if (showing != lastShowing) {
            browser.setVisible(showing);
            lastShowing = showing;
        }
    }

    @Override
    protected void paint(Graphics g) {
        start();
        follow();
        if (failure != null) {
            g.font(font()).color(theme().secondaryText()).drawString(failure, 16, g.centeredBaseline(16, 24));
        }
    }
}
