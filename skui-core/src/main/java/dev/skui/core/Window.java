package dev.skui.core;

import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.KeyStroke;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Theme;
import dev.skui.core.window.FrameWindow;
import dev.skui.platform.CursorShape;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.WindowSpec;
import dev.skui.render.Fonts;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * A top-level window hosting a component tree: Skui's custom frame ({@link FrameWindow}) plus a
 * {@link RootPane}. Use {@link Frame} for application windows and {@link Dialog} for dialogs.
 */
public abstract class Window implements RootHost {
    private static final System.Logger LOG = System.getLogger("dev.skui");

    final RootPane root = new RootPane(this);
    private FrameWindow frame;
    private String title;
    private String titleInfo;
    private boolean titleShown = true;
    private float uiScale = dev.skui.core.theme.Metrics.uiScale();
    private float width = 640, height = 480;
    private boolean resizable = true, closed;
    Theme pinnedTheme;
    private BooleanSupplier onClosing = () -> true;
    private int iconSize;
    private byte[] iconPixels;
    private final List<Runnable> closeListeners = new ArrayList<>();
    final List<Window> owned = new ArrayList<>();

    protected Window(String title) { this.title = title; }

    // ---- content ----------------------------------------------------------------------------------

    public RootPane getRootPane() { return root; }

    public Component getContent() { return root.getContent(); }

    public void setContent(Component c) { root.setContent(c); }

    // ---- properties -------------------------------------------------------------------------------

    public String getTitle() { return title; }

    public void setTitle(String t) {
        title = t;
        if (frame != null) frame.setTitle(t);
    }

    /** Secondary text at the left of the title bar; see {@link ProcessMonitor} for a live PID/CPU/RAM readout. */
    public void setTitleInfo(String info) {
        titleInfo = info;
        if (frame != null) frame.setTitleInfo(info);
    }

    public String getTitleInfo() { return titleInfo; }

    /** Whether the frame draws the window title, centred; off when the app shows its own title in the title bar. */
    public void setTitleShown(boolean shown) {
        titleShown = shown;
        if (frame != null) frame.setTitleShown(shown);
    }

    /** The title bar's component area (menu bar, app buttons); see {@link TitleBar}. */
    public TitleBar getTitleBar() { return root.getTitleBar(); }

    /** Zoom factor for this window's whole UI (default {@link dev.skui.core.theme.Metrics#uiScale()}). Live. */
    public float getUiScale() { return uiScale; }

    public void setUiScale(float s) {
        uiScale = Math.max(0.5f, Math.min(4f, s));
        if (frame != null) frame.setUiScale(uiScale);
        root.revalidate();
        root.repaint();
    }

    public void setResizable(boolean r) {
        if (frame != null) throw new IllegalStateException("setResizable must be called before show()");
        resizable = r;
    }

    /** Content size (excluding the title bar), in logical pixels. Before {@link #show()} this sets the initial size. */
    public void setSize(float w, float h) {
        width = w;
        height = h;
    }

    public float getWidth() { return frame != null ? frame.contentWidth() : width; }

    public float getHeight() { return frame != null ? frame.contentHeight() : height; }

    /** Sizes the window to fit its content's preferred size. */
    public void pack() {
        Size p = root.getPreferredSize();
        setSize((float) Math.ceil(Math.max(p.width(), 160)), (float) Math.ceil(Math.max(p.height(), 60)));
    }

    /** Called when the user clicks close; return false to keep the window open (e.g. "unsaved changes?"). */
    public void setOnClosing(BooleanSupplier handler) { onClosing = handler; }

    public void addCloseListener(Runnable r) { closeListeners.add(r); }

    /** Window-wide shortcut. */
    public void bindKey(String keyStroke, Runnable action) { root.registerAccelerator(KeyStroke.parse(keyStroke), action); }

    @Override
    public Theme theme() {
        if (pinnedTheme != null) return pinnedTheme;
        if (frame != null) return frame.theme();
        return Theme.fromAppearance(Skui.platform().appearance());
    }

    /** Pins a theme; {@code null} follows the system appearance again. */
    public void setTheme(Theme t) {
        pinnedTheme = t;
        if (frame != null) {
            if (t != null) frame.setTheme(t); else frame.followSystemTheme();
        }
        root.repaint();
    }

    public boolean isShowing() { return frame != null && !closed; }

    public FrameWindow frameWindow() { return frame; }

    /** Sets the application icon (taskbar, Alt+Tab) from a square image; see {@link dev.skui.platform.NativeWindow#setIcon}. */
    public void setIcon(Image image) {
        int size = Math.min(image.getWidth(), image.getHeight());
        try (Bitmap bitmap = new Bitmap()) {
            bitmap.allocPixels(new ImageInfo(size, size,
                    ColorType.BGRA_8888, ColorAlphaType.UNPREMUL));
            image.readPixels(bitmap, 0, 0);
            iconPixels = bitmap.readPixels();
        }
        iconSize = size;
        if (frame != null) frame.nativeWindow().setIcon(iconSize, iconPixels);
    }

    // ---- lifecycle --------------------------------------------------------------------------------

    public void show() {
        if (frame != null) return;
        closed = false;
        float s = uiScale;
        WindowSpec spec = new WindowSpec(title, Math.round(width * s), Math.round((height + FrameWindow.TITLE_HEIGHT) * s), resizable, WindowSpec.Decorations.CUSTOM);
        frame = new FrameWindow(Skui.platform(), spec, new Content());
        frame.setUiScale(s);
        if (pinnedTheme != null) frame.setTheme(pinnedTheme);
        frame.setTitleInfo(titleInfo);
        frame.setTitleShown(titleShown);
        frame.setOnCloseRequested(this::requestClose);
        if (iconPixels != null) frame.nativeWindow().setIcon(iconSize, iconPixels);
        Size min = root.getMinimumSize();
        if (resizable) frame.nativeWindow().setMinimumSize(Math.round(Math.max(min.width(), 160) * s), Math.round((Math.max(min.height(), 60) + FrameWindow.TITLE_HEIGHT) * s));
        onShow(frame);
        Skui.windowOpened();
        frame.nativeWindow().show();
        frame.repaint();
    }

    protected void onShow(FrameWindow fw) {}

    /** Behaves like the user clicking the close button (asks {@link #setOnClosing}). */
    public void requestClose() {
        if (onClosing.getAsBoolean()) close();
    }

    public void close() {
        if (frame == null || closed) return;
        closed = true;
        for (Window w : List.copyOf(owned)) w.close();
        root.closeAllPopups();
        onClose();
        FrameWindow f = frame;
        frame = null;
        f.close();
        for (Runnable r : List.copyOf(closeListeners)) r.run();
        Skui.windowClosed();
    }

    protected void onClose() {}

    // ---- RootHost ---------------------------------------------------------------------------------

    @Override public void requestFrame() { if (frame != null) frame.repaint(); }

    @Override public void setCursor(CursorShape cursor) { if (frame != null) frame.setCursor(cursor); }

    @Override public boolean isActive() { return frame != null && frame.nativeWindow().state().active(); }

    // ---- platform → root pane ---------------------------------------------------------------------

    private final class Content implements FrameWindow.Content {
        @Override
        public void paint(Graphics g, float w, float h) {
            try {
                g.font(Fonts.defaultFont());
                root.paintRoot(g, w, h);
            } catch (RuntimeException ex) {
                LOG.log(System.Logger.Level.ERROR, "paint failed", ex);
            }
        }

        @Override
        public void onEvent(FrameWindow window, PlatformEvent e) {
            try {
                switch (e) {
                    case PlatformEvent.MouseEntered m -> root.pointerMoved((float) m.x(), (float) m.y(), 0);
                    case PlatformEvent.MouseMoved m -> root.pointerMoved((float) m.x(), (float) m.y(), m.mods());
                    case PlatformEvent.MouseExited m -> root.pointerExited();
                    case PlatformEvent.MouseButtonEvent b -> root.pointerButton((float) b.x(), (float) b.y(), b.button(), b.pressed(), b.mods());
                    case PlatformEvent.Scroll s -> root.scroll((float) s.x(), (float) s.y(), (float) s.deltaX(), (float) s.deltaY(), s.mods());
                    case PlatformEvent.Key k -> root.key(new KeyEvent(k.pressed() ? KeyEvent.Type.PRESSED : KeyEvent.Type.RELEASED, k.keySym(), null, k.repeat(), k.mods()));
                    case PlatformEvent.TextInput t -> root.key(new KeyEvent(KeyEvent.Type.TYPED, 0, t.text(), false, 0));
                    case PlatformEvent.FocusChanged f -> root.windowFocusChanged(f.focused());
                    case PlatformEvent.DragEntered d -> root.dragEntered((float) d.x(), (float) d.y(), d.mimeTypes());
                    case PlatformEvent.DragMoved d -> root.dragMoved((float) d.x(), (float) d.y());
                    case PlatformEvent.DragExited d -> root.dragExited();
                    case PlatformEvent.Dropped d -> root.dropped((float) d.x(), (float) d.y(), d.uris(), d.text());
                    case PlatformEvent.StateChanged s -> root.windowFocusChanged(s.state().active());
                    default -> {}
                }
            } catch (RuntimeException ex) {
                LOG.log(System.Logger.Level.ERROR, "event handling failed: " + e, ex);
            }
        }

        @Override
        public void onThemeChanged(FrameWindow window, Theme theme) { root.repaint(); }

        @Override
        public void paintTitleBar(Graphics g, float w, float h) {
            try {
                g.font(Fonts.defaultFont());
                root.paintTitleBar(g);
            } catch (RuntimeException ex) {
                LOG.log(System.Logger.Level.ERROR, "title bar paint failed", ex);
            }
        }

        @Override
        public boolean isTitleBarInteractive(double x, double y) { return root.isTitleBarInteractive((float) x, (float) y); }

        @Override
        public float titleBarLeadingWidth() { return root.getTitleBar().leadingWidth(); }

        @Override
        public float titleBarTitleX() { return root.getTitleBar().titleX(); }
    }
}
