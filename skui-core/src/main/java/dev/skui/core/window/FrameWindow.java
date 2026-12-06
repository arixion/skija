package dev.skui.core.window;

import dev.skui.core.theme.Theme;
import dev.skui.platform.Appearance;
import dev.skui.platform.CursorShape;
import dev.skui.platform.FrameConfig;
import dev.skui.platform.HitRegion;
import dev.skui.platform.Insets;
import dev.skui.platform.NativeWindow;
import dev.skui.platform.Platform;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.PlatformEvent.MouseButton;
import dev.skui.platform.WindowAction;
import dev.skui.platform.WindowSpec;
import dev.skui.platform.WindowState;
import dev.skui.render.Fonts;
import dev.skui.render.Graphics;
import dev.skui.render.RenderContext;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.FilterBlurMode;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontStyle;
import io.github.humbleui.skija.MaskFilter;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.types.RRect;

import java.util.function.Consumer;

/**
 * A top-level window with a Skui-drawn frame: drop shadow, rounded corners, title bar and
 * minimize/maximize/close buttons. The OS never draws a frame, but all window-manager behaviour stays
 * native — the platform asks {@link #hitTest} what each point means and performs moves (with edge
 * snapping/tiling), resizes, double-click maximize and the window menu itself.
 *
 * <p>Corners square off and the shadow disappears when maximized, fullscreen or snapped, matching how
 * native windows look in those states. Content is painted below the title bar in content coordinates.
 *
 * <p>Colours come from a {@link Theme} that follows the system appearance (light/dark, accent colour,
 * contrast) live, unless the application pins one with {@link #setTheme}.
 */
public final class FrameWindow {

    /** What the application draws inside the frame. Mouse event coordinates are content-relative. */
    public interface Content {
        void paint(Graphics g, float width, float height);

        default void onEvent(FrameWindow window, PlatformEvent event) {}

        /** The window's theme changed (e.g. the user switched the system to dark mode). */
        default void onThemeChanged(FrameWindow window, Theme theme) {}

        /**
         * Paints components hosted in the title bar (menu bar, app buttons). Called after the content with
         * the origin at the title bar's top-left, in UI units; the frame has already drawn the background,
         * the title and the window buttons.
         */
        default void paintTitleBar(Graphics g, float width, float height) {}

        /**
         * Whether (x, y) — content coordinates, so y is negative inside the title bar — is on an interactive
         * component hosted in the title bar. Such points get pointer events; the rest of the bar stays a
         * native drag area.
         */
        default boolean isTitleBarInteractive(double x, double y) { return false; }

        /** Width taken by title-bar components at the left (UI units); the title and info text keep clear of it. */
        default float titleBarLeadingWidth() { return 0; }

        /** Where a title-bar title component starts (UI units), or NaN when there is none; the info text stops short of it. */
        default float titleBarTitleX() { return Float.NaN; }
    }

    // Compact metrics (logical px)
    public static final float TITLE_HEIGHT = 32;
    private static final float CORNER_RADIUS = 10;
    private static final Insets SHADOW = new Insets(20, 26, 32, 26);
    private static final int OUTER_RESIZE_BAND = 10;
    private static final float INNER_RESIZE_BAND = 5;
    private static final float CORNER_GRAB = 18;
    static final float BUTTON_RADIUS = 9;
    static final float BUTTON_SPACING = 24;
    static final float BUTTON_INSET = 16;

    private final Platform platform;
    private final NativeWindow window;
    private final RenderContext ctx;
    private final Content content;
    private final boolean resizable;
    private String title;
    private String titleInfo;
    private boolean titleShown = true;
    private Runnable onCloseRequested;

    private HitRegion hover = HitRegion.NOWHERE;
    private HitRegion pressedButton;
    private boolean pointerInContent, contentCapture;
    private CursorShape contentCursor = CursorShape.DEFAULT;

    private final Paint paint = new Paint().setAntiAlias(true);
    private final Font titleFont = Fonts.ui(13.5f, FontStyle.BOLD);
    private final Font infoFont = Fonts.ui(12f, FontStyle.NORMAL);
    private float uiScale = dev.skui.core.theme.Metrics.uiScale();
    private Theme theme;
    private boolean followSystemTheme = true;
    private final Consumer<Appearance> appearanceListener = this::onAppearanceChanged;

    public FrameWindow(Platform platform, String title, int width, int height, Content content) {
        this(platform, new WindowSpec(title, width, height, true, WindowSpec.Decorations.CUSTOM), content);
    }

    public FrameWindow(Platform platform, WindowSpec spec, Content content) {
        this.platform = platform;
        this.content = content;
        this.title = spec.title();
        this.resizable = spec.resizable();
        this.onCloseRequested = platform::exit;
        this.window = platform.createWindow(spec, (w, e) -> onEvent(e));
        this.window.setFrame(new FrameConfig(SHADOW, OUTER_RESIZE_BAND, this::hitTest));
        this.theme = Theme.fromAppearance(platform.appearance());
        platform.addAppearanceListener(appearanceListener);
        this.ctx = new RenderContext(window);
    }

    // ---- public API -------------------------------------------------------------------------------

    public NativeWindow nativeWindow() { return window; }
    public RenderContext renderContext() { return ctx; }
    public String title() { return title; }

    public void setTitle(String title) {
        this.title = title;
        window.setTitle(title); // still used by the taskbar, alt-tab, window menu
        repaint();
    }

    public void repaint() { window.requestFrame(); }

    /**
     * Small secondary text at the left of the title bar (e.g. process id and resource usage); null hides it.
     * The centred title keeps clear of it.
     */
    public void setTitleInfo(String info) {
        if (java.util.Objects.equals(info, titleInfo)) return;
        titleInfo = info;
        repaint();
    }

    public String titleInfo() { return titleInfo; }

    /** Whether the frame draws the window title, centred (the app may show its own title in the title bar). */
    public void setTitleShown(boolean shown) {
        titleShown = shown;
        repaint();
    }

    public Theme theme() { return theme; }

    /** Pins a theme, ignoring further system appearance changes. */
    public void setTheme(Theme theme) {
        this.followSystemTheme = false;
        applyTheme(theme);
    }

    /** Goes back to following the system appearance. */
    public void followSystemTheme() {
        this.followSystemTheme = true;
        applyTheme(Theme.fromAppearance(platform.appearance()));
    }

    private void onAppearanceChanged(Appearance a) {
        if (followSystemTheme) applyTheme(Theme.fromAppearance(a));
    }

    private void applyTheme(Theme t) {
        if (t.equals(theme)) return;
        this.theme = t;
        content.onThemeChanged(this, t);
        repaint();
    }

    /** Cursor shown while the pointer is over the content area. */
    public void setCursor(CursorShape cursor) {
        contentCursor = cursor;
        if (pointerInContent) window.setCursor(cursor);
    }

    /** Called for the close button and for WM close requests (Alt+F4, taskbar). Default: exit the loop. */
    public void setOnCloseRequested(Runnable r) { this.onCloseRequested = r; }

    /** Where content x = 0, y = 0 is, in window pixels (logical, before the platform scale). */
    public float contentLeft() { return window.frameMargins().left(); }

    public float contentTop() { return window.frameMargins().top() + titleHeight(); }

    /** Content size in UI units (surface pixels divided by the UI scale). */
    public float contentWidth() { return frameWidth() / uiScale; }
    public float contentHeight() { return (frameHeight() - titleHeight()) / uiScale; }

    /** How much larger than logical size the title bar and content are drawn. */
    public float uiScale() { return uiScale; }

    public void setUiScale(float s) {
        uiScale = Math.max(0.5f, Math.min(4f, s));
        repaint();
    }

    public void close() {
        platform.removeAppearanceListener(appearanceListener);
        ctx.close();
        window.close();
    }

    // ---- geometry ---------------------------------------------------------------------------------

    private float frameWidth() {
        Insets m = window.frameMargins();
        return window.width() - m.left() - m.right();
    }

    private float frameHeight() {
        Insets m = window.frameMargins();
        return window.height() - m.top() - m.bottom();
    }

    /** Title bar height in surface pixels. */
    private float titleHeight() { return window.state().fullscreen() ? 0 : TITLE_HEIGHT * uiScale; }

    private boolean showsButton(HitRegion b) {
        WindowState st = window.state();
        return switch (b) {
            case CLOSE_BUTTON -> true;
            case MAXIMIZE_BUTTON -> resizable && st.can(WindowAction.MAXIMIZE);
            case MINIMIZE_BUTTON -> st.can(WindowAction.MINIMIZE);
            default -> false;
        };
    }

    /** Button centre x relative to the frame, or NaN if hidden. Order from the right: close, maximize, minimize. */
    private float buttonCenterX(HitRegion b) {
        float x = frameWidth() / uiScale - BUTTON_INSET;
        for (HitRegion candidate : new HitRegion[]{HitRegion.CLOSE_BUTTON, HitRegion.MAXIMIZE_BUTTON, HitRegion.MINIMIZE_BUTTON}) {
            if (!showsButton(candidate)) continue;
            if (candidate == b) return x;
            x -= BUTTON_SPACING;
        }
        return Float.NaN;
    }

    /** Maps a window-surface point to frame semantics; the platform turns this into native behaviour. */
    public HitRegion hitTest(double x, double y) {
        Insets m = window.frameMargins();
        WindowState st = window.state();
        double rx = x - m.left(), ry = y - m.top();
        float fw = frameWidth(), fh = frameHeight();

        boolean beyondBand = rx < -OUTER_RESIZE_BAND || ry < -OUTER_RESIZE_BAND
                || rx > fw + OUTER_RESIZE_BAND || ry > fh + OUTER_RESIZE_BAND;
        if (beyondBand) return HitRegion.NOWHERE;

        if (resizable && !st.maximized() && !st.fullscreen()) {
            boolean canL = !st.tiledLeft(), canR = !st.tiledRight(), canT = !st.tiledTop(), canB = !st.tiledBottom();
            boolean l = canL && rx < INNER_RESIZE_BAND, r = canR && rx > fw - INNER_RESIZE_BAND;
            boolean t = canT && ry < INNER_RESIZE_BAND, b = canB && ry > fh - INNER_RESIZE_BAND;
            if (t || b) { l |= canL && rx < CORNER_GRAB; r |= canR && rx > fw - CORNER_GRAB; }
            if (l || r) { t |= canT && ry < CORNER_GRAB; b |= canB && ry > fh - CORNER_GRAB; }
            if (t && l) return HitRegion.RESIZE_TOP_LEFT;
            if (t && r) return HitRegion.RESIZE_TOP_RIGHT;
            if (b && l) return HitRegion.RESIZE_BOTTOM_LEFT;
            if (b && r) return HitRegion.RESIZE_BOTTOM_RIGHT;
            if (t) return HitRegion.RESIZE_TOP;
            if (b) return HitRegion.RESIZE_BOTTOM;
            if (l) return HitRegion.RESIZE_LEFT;
            if (r) return HitRegion.RESIZE_RIGHT;
        }
        if (rx < 0 || ry < 0 || rx >= fw || ry >= fh) return HitRegion.NOWHERE;
        if (ry < titleHeight()) {
            for (HitRegion b : new HitRegion[]{HitRegion.CLOSE_BUTTON, HitRegion.MAXIMIZE_BUTTON, HitRegion.MINIMIZE_BUTTON}) {
                float cx = buttonCenterX(b);
                if (!Float.isNaN(cx) && Math.hypot(rx / uiScale - cx, ry / uiScale - TITLE_HEIGHT / 2) <= BUTTON_RADIUS + 2) return b;
            }
            if (content.isTitleBarInteractive(rx / uiScale, ry / uiScale - TITLE_HEIGHT)) return HitRegion.CLIENT;
            return HitRegion.CAPTION;
        }
        return HitRegion.CLIENT;
    }

    // ---- events -----------------------------------------------------------------------------------

    private void onEvent(PlatformEvent e) {
        switch (e) {
            case PlatformEvent.FrameRequested f -> render();
            case PlatformEvent.Resized r -> repaint();
            case PlatformEvent.ScaleChanged s -> repaint();
            case PlatformEvent.StateChanged s -> { repaint(); content.onEvent(this, e); }
            case PlatformEvent.FocusChanged f -> content.onEvent(this, e);
            case PlatformEvent.CloseRequested c -> onCloseRequested.run();
            case PlatformEvent.MouseEntered m -> pointer(m.x(), m.y(), e);
            case PlatformEvent.MouseMoved m -> pointer(m.x(), m.y(), e);
            case PlatformEvent.MouseExited m -> {
                setHover(HitRegion.NOWHERE);
                leaveContent();
            }
            case PlatformEvent.MouseButtonEvent b -> button(b);
            case PlatformEvent.Scroll s -> {
                if (hitTest(s.x(), s.y()) == HitRegion.CLIENT) {
                    content.onEvent(this, new PlatformEvent.Scroll(cx(s.x()), cy(s.y()), s.deltaX(), s.deltaY(),
                            s.discreteX(), s.discreteY(), s.mods()));
                }
            }
            case PlatformEvent.DragEntered d -> content.onEvent(this, new PlatformEvent.DragEntered(cx(d.x()), cy(d.y()), d.mimeTypes()));
            case PlatformEvent.DragMoved d -> content.onEvent(this, new PlatformEvent.DragMoved(cx(d.x()), cy(d.y())));
            case PlatformEvent.Dropped d -> content.onEvent(this, new PlatformEvent.Dropped(cx(d.x()), cy(d.y()), d.uris(), d.text()));
            default -> content.onEvent(this, e);
        }
    }

    private double cx(double x) { return (x - window.frameMargins().left()) / uiScale; }
    private double cy(double y) { return (y - window.frameMargins().top() - titleHeight()) / uiScale; }

    private void pointer(double x, double y, PlatformEvent original) {
        HitRegion r = hitTest(x, y);
        setHover(r);
        if (r == HitRegion.CLIENT || contentCapture) {
            if (!pointerInContent) {
                pointerInContent = true;
                window.setCursor(contentCursor);
                content.onEvent(this, new PlatformEvent.MouseEntered(cx(x), cy(y)));
            }
            content.onEvent(this, new PlatformEvent.MouseMoved(cx(x), cy(y), 0));
        } else {
            leaveContent();
            window.setCursor(CursorShape.DEFAULT);
        }
    }

    private void leaveContent() {
        if (pointerInContent && !contentCapture) {
            pointerInContent = false;
            content.onEvent(this, new PlatformEvent.MouseExited());
        }
    }

    private void setHover(HitRegion r) {
        if (r != hover) {
            boolean affectsButtons = hover.isFrameButton() || r.isFrameButton();
            hover = r;
            if (affectsButtons) repaint();
        }
    }

    private void button(PlatformEvent.MouseButtonEvent b) {
        HitRegion r = hitTest(b.x(), b.y());
        if (b.pressed()) {
            if (r.isFrameButton() && b.button() == MouseButton.LEFT) {
                pressedButton = r;
                repaint();
                return;
            }
            if (r == HitRegion.CLIENT) {
                contentCapture = true;
                content.onEvent(this, new PlatformEvent.MouseButtonEvent(cx(b.x()), cy(b.y()), b.button(), true, b.mods()));
            }
            return;
        }
        // release
        if (pressedButton != null) {
            HitRegion was = pressedButton;
            pressedButton = null;
            repaint();
            if (r == was) {
                switch (was) {
                    case CLOSE_BUTTON -> onCloseRequested.run();
                    case MAXIMIZE_BUTTON -> window.setMaximized(!window.state().maximized());
                    case MINIMIZE_BUTTON -> window.minimize();
                    default -> {}
                }
            }
            return;
        }
        if (contentCapture) {
            contentCapture = false;
            content.onEvent(this, new PlatformEvent.MouseButtonEvent(cx(b.x()), cy(b.y()), b.button(), false, b.mods()));
            if (r != HitRegion.CLIENT) leaveContent();
        }
    }

    // ---- painting ---------------------------------------------------------------------------------

    private void render() {
        ctx.frame(this::paintWindow);
    }

    private void paintWindow(Graphics g) {
        Canvas c = g.canvas();
        WindowState st = window.state();
        Insets m = window.frameMargins();
        float fx = m.left(), fy = m.top(), fw = frameWidth(), fh = frameHeight();
        float radius = st.isAttached() || window.systemRoundsCorners() ? 0 : CORNER_RADIUS; // the system may round them itself
        RRect frame = RRect.makeXYWH(fx, fy, fw, fh, radius);

        c.clear(0x00000000);

        // Shadow (only where margins exist: floating windows / untiled sides)
        if (!m.equals(Insets.ZERO)) {
            boolean active = st.active();
            try (MaskFilter soft = MaskFilter.makeBlur(FilterBlurMode.NORMAL, active ? 8f : 5f);
                 MaskFilter tight = MaskFilter.makeBlur(FilterBlurMode.NORMAL, 1f)) {
                c.drawRRect(RRect.makeXYWH(fx, fy + (active ? 5 : 2), fw, fh, radius),
                        paint.setMode(PaintMode.FILL).setColor(active ? theme.shadow() : theme.shadowInactive()).setMaskFilter(soft));
                c.drawRRect(frame, paint.setColor(theme.shadowAmbient()).setMaskFilter(tight));
                paint.setMaskFilter(null);
            }
        }

        int save = c.save();
        c.clipRRect(frame, true);
        g.color(theme.windowBackground()).fillRect(fx, fy, fw, fh); // one surface: title bar shares the window background

        float th = titleHeight();

        int contentSave = c.save();
        c.translate(fx, fy + th);
        c.clipRect(io.github.humbleui.types.Rect.makeXYWH(0, 0, fw, fh - th));
        c.scale(uiScale, uiScale);
        content.paint(g, fw / uiScale, (fh - th) / uiScale);
        c.restoreToCount(contentSave);
        if (th > 0) { // title-bar components, painted after the content so its layout is current
            int tb = c.save();
            c.translate(fx, fy);
            c.clipRect(io.github.humbleui.types.Rect.makeXYWH(0, 0, fw, th));
            c.scale(uiScale, uiScale);
            content.paintTitleBar(g, fw / uiScale, TITLE_HEIGHT);
            c.restoreToCount(tb);
            // title, info text and window buttons last: the content pass has laid out the title-bar components,
            // so their width is known when the title keeps clear of them
            int titleSave = c.save();
            c.translate(fx, fy);
            c.scale(uiScale, uiScale);
            paintTitleBar(g, 0, 0, fw / uiScale, st.active());
            c.restoreToCount(titleSave);
        }
        c.restoreToCount(save);
        // No border stroke: the window edge is defined by its shadow alone.
    }

    private void paintTitleBar(Graphics g, float fx, float fy, float fw, boolean active) {
        // Title, centred but kept clear of the buttons
        Font prev = g.font();
        float reserved = BUTTON_INSET + 3 * BUTTON_SPACING;
        float leading = content.titleBarLeadingWidth();
        float left = leading > 0 ? leading + 6 : 14;
        reserved = Math.max(reserved, left + 12);
        if (titleInfo != null && !titleInfo.isEmpty()) {
            g.font(infoFont);
            float infoX = fx + left;
            float room = fw / 2 - 80 - (left - 14);
            float titleX = content.titleBarTitleX();
            if (!Float.isNaN(titleX)) room = Math.min(room, titleX - left - 12);
            String info = ellipsize(g, titleInfo, Math.max(0, room));
            g.color(theme.titleTextInactive()).drawString(info, infoX, fy + TITLE_HEIGHT / 2 + 4);
            reserved = Math.max(reserved, left + g.stringWidth(info) + 12);
        }
        g.font(titleFont);
        // centred on the window when that is clear of the left-hand content; otherwise centred in the free space
        float right = BUTTON_INSET + 3 * BUTTON_SPACING;
        float freeL = reserved == BUTTON_INSET + 3 * BUTTON_SPACING ? right : reserved, freeR = fw - right;
        String text = ellipsize(g, title, Math.max(0, freeR - freeL));
        float tw = g.stringWidth(text), tx = (fw - tw) / 2;
        if (tx < freeL) tx = freeL + Math.max(0, (freeR - freeL - tw) / 2);
        if (titleShown) g.color(active ? theme.titleText() : theme.titleTextInactive()).drawString(text, fx + tx, fy + TITLE_HEIGHT / 2 + 4.5f);
        g.font(prev);

        float cy = fy + TITLE_HEIGHT / 2;
        for (HitRegion b : new HitRegion[]{HitRegion.CLOSE_BUTTON, HitRegion.MAXIMIZE_BUTTON, HitRegion.MINIMIZE_BUTTON}) {
            float bx = buttonCenterX(b);
            if (!Float.isNaN(bx)) paintButton(g, b, fx + bx, cy, active);
        }
    }

    private void paintButton(Graphics g, HitRegion b, float cx, float cy, boolean active) {
        boolean hovered = hover == b, pressed = pressedButton == b && hovered;
        int bg = pressed ? theme.titleButtonPressed() : hovered ? theme.titleButtonHover() : active ? theme.titleButton() : 0;
        if (b == HitRegion.CLOSE_BUTTON && (hovered || pressed)) bg = pressed ? theme.closePressed() : theme.closeHover();
        if ((bg >>> 24) != 0) g.color(bg).fillCircle(cx, cy, BUTTON_RADIUS);

        int fg = b == HitRegion.CLOSE_BUTTON && hovered ? 0xFFFFFFFF : active ? theme.titleIcon() : theme.titleIconInactive();
        g.color(fg).strokeWidth(1.25f);
        float s = 3.5f;
        switch (b) {
            case CLOSE_BUTTON -> {
                g.drawLine(cx - s + 0.5f, cy - s + 0.5f, cx + s - 0.5f, cy + s - 0.5f);
                g.drawLine(cx - s + 0.5f, cy + s - 0.5f, cx + s - 0.5f, cy - s + 0.5f);
            }
            case MAXIMIZE_BUTTON -> {
                if (window.state().maximized()) { // "restore": two overlapping squares
                    g.drawRoundRect(cx - s, cy - s + 2.5f, 2 * s - 2.5f, 2 * s - 2.5f, 1.5f);
                    g.drawLine(cx - s + 2.5f, cy - s, cx + s, cy - s);
                    g.drawLine(cx + s, cy - s, cx + s, cy + s - 2.5f);
                } else {
                    g.drawRoundRect(cx - s, cy - s, 2 * s, 2 * s, 1.5f);
                }
            }
            case MINIMIZE_BUTTON -> g.drawLine(cx - s, cy + 0.5f, cx + s, cy + 0.5f);
            default -> {}
        }
    }

    private static String ellipsize(Graphics g, String s, float max) {
        if (g.stringWidth(s) <= max) return s;
        String ell = "…";
        int n = s.length();
        while (n > 0 && g.stringWidth(s.substring(0, n) + ell) > max) n--;
        return n == 0 ? "" : s.substring(0, n) + ell;
    }
}
