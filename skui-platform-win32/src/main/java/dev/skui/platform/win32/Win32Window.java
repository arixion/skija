package dev.skui.platform.win32;

import dev.skui.platform.CursorShape;
import dev.skui.platform.FrameConfig;
import dev.skui.platform.HitRegion;
import dev.skui.platform.Insets;
import dev.skui.platform.Keys;
import dev.skui.platform.NativeWindow;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.PlatformEvent.Mods;
import dev.skui.platform.PlatformEvent.MouseButton;
import dev.skui.platform.PlatformEventListener;
import dev.skui.platform.ResizeEdge;
import dev.skui.platform.SurfaceTarget;
import dev.skui.platform.WindowSpec;
import dev.skui.platform.WindowState;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * A top-level window without a native frame. WM_NCCALCSIZE makes the whole window client area and
 * WM_NCHITTEST answers from the toolkit's hit-tester, so Windows still moves, snaps, resizes, maximizes on
 * double-click and shows the window menu natively, while DWM adds the shadow and (Windows 11) rounded corners.
 * Frame margins are therefore always zero.
 */
final class Win32Window implements NativeWindow, SurfaceTarget.Raster {

    /** Logical pixels scrolled per wheel notch (Wayland mice report 10–15; ScrollPane multiplies by 2.5). */
    private static final double SCROLL_PER_NOTCH = 20;
    private static final long FRAME_INTERVAL_NS = 16_000_000L;
    /** Minimum gap, in logical pixels, between a newly opened window and the top and bottom of the work area. */
    private static final int SCREEN_MARGIN = 40;

    private final Win32Platform platform;
    private final PlatformEventListener listener;
    private final WindowSpec spec;
    MemorySegment hwnd = Win32.NULL;

    private int devW, devH;
    private float scale = 1f;
    private int lastW = -1, lastH = -1;
    private int minW = 160, minH = 100;
    private FrameConfig frame;
    private WindowState state = WindowState.INITIAL;
    private Win32Window parent;

    private boolean closed, shownOnce, frameWanted, deliveryScheduled, mouseInside;
    private long lastPresentNanos;
    private CursorShape cursor = CursorShape.DEFAULT;
    private int lastHit = Win32.HTCLIENT;
    private int wheelAccX, wheelAccY;
    private char highSurrogate;

    private Arena pixelArena;
    private MemorySegment pixels;
    private int pixW, pixH;

    private int[] restoreRect;
    private long restoreStyle;

    Win32Window(Win32Platform platform, WindowSpec spec, PlatformEventListener listener) {
        this.platform = platform;
        this.spec = spec;
        this.listener = listener;
    }

    /** Called by the platform while it records this window as the one being created. */
    void create() {
        int style;
        if (spec.decorations() == WindowSpec.Decorations.NONE) style = Win32.WS_POPUP;
        else if (spec.resizable()) style = Win32.WS_CAPTION | Win32.WS_SYSMENU | Win32.WS_THICKFRAME | Win32.WS_MINIMIZEBOX | Win32.WS_MAXIMIZEBOX;
        else style = Win32.WS_CAPTION | Win32.WS_SYSMENU | Win32.WS_MINIMIZEBOX;
        style |= Win32.WS_CLIPCHILDREN; // painting leaves embedded child windows (web views) alone

        try (Arena a = Arena.ofConfined()) {
            MemorySegment h = Win32.createWindowEx(0, platform.classNameW, Win32.wstr(a, spec.title()), style,
                    Win32.CW_USEDEFAULT, Win32.CW_USEDEFAULT, 100, 100, Win32.NULL, platform.instance);
            if (h.equals(Win32.NULL)) throw new IllegalStateException("CreateWindowExW failed");
            hwnd = h;
        }
        if (!spec.resizable()) { minW = spec.width(); minH = spec.height(); }
        scale = Win32.dpiForWindow(hwnd) / 96f;
        systemRoundsCorners = spec.decorations() != WindowSpec.Decorations.NONE && Win32.enableDwmFrame(hwnd);

        int[] work = Win32.monitorRects(hwnd)[1];
        int margin = Math.round(SCREEN_MARGIN * scale); // a tall window still leaves screen above and below it
        int w = Math.min(Math.round(spec.width() * scale), work[2] - work[0]);
        int h = Math.min(Math.round(spec.height() * scale), work[3] - work[1] - 2 * margin);
        int x = work[0] + Math.max(0, (work[2] - work[0] - w) / 2);
        int y = work[1] + Math.max(0, (work[3] - work[1] - h) / 2);
        Win32.setWindowPos(hwnd, Win32.NULL, x, y, w, h, Win32.SWP_NOZORDER | Win32.SWP_NOACTIVATE | Win32.SWP_FRAMECHANGED);
        int[] c = Win32.clientRect(hwnd);
        devW = c[2] - c[0];
        devH = c[3] - c[1];
        lastW = width();
        lastH = height();
    }

    private void post(PlatformEvent e) {
        platform.defer(() -> {
            if (!closed) listener.onEvent(this, e);
        });
    }

    // ---- window procedure ------------------------------------------------------------------------

    /** Returns the message result, or null to fall through to DefWindowProc. */
    Long handle(int msg, long wp, long lp) {
        switch (msg) {
            case Win32.WM_NCCALCSIZE -> {
                // Whole window is client area. Maximized windows extend past the monitor by the (invisible) frame
                // thickness, so pull the client rect back in to keep content on screen.
                if (wp != 0 && Win32.isZoomed(hwnd)) {
                    int dpi = Win32.dpiForWindow(hwnd);
                    int pad = Win32.systemMetricForDpi(Win32.SM_CXPADDEDBORDER, dpi);
                    int fx = Win32.systemMetricForDpi(Win32.SM_CXFRAME, dpi) + pad;
                    int fy = Win32.systemMetricForDpi(Win32.SM_CYFRAME, dpi) + pad;
                    MemorySegment r = MemorySegment.ofAddress(lp).reinterpret(16);
                    r.set(JAVA_INT, 0, r.get(JAVA_INT, 0) + fx);
                    r.set(JAVA_INT, 4, r.get(JAVA_INT, 4) + fy);
                    r.set(JAVA_INT, 8, r.get(JAVA_INT, 8) - fx);
                    r.set(JAVA_INT, 12, r.get(JAVA_INT, 12) - fy);
                }
                return 0L;
            }
            case Win32.WM_NCHITTEST -> {
                int[] p = Win32.screenToClient(hwnd, Win32.loWordSigned(lp), Win32.hiWordSigned(lp));
                lastHit = hitTest(p[0] / scale, p[1] / scale);
                return (long) lastHit;
            }
            case Win32.WM_SETCURSOR -> {
                if (Win32.loWord(lp) == Win32.HTCLIENT) {
                    applyCursor();
                    return 1L;
                }
                return null;
            }
            case Win32.WM_GETMINMAXINFO -> {
                MemorySegment mmi = MemorySegment.ofAddress(lp).reinterpret(40);
                mmi.set(JAVA_INT, 24, Math.round(minW * scale));
                mmi.set(JAVA_INT, 28, Math.round(minH * scale));
                if (!spec.resizable()) {
                    mmi.set(JAVA_INT, 32, Math.round(minW * scale));
                    mmi.set(JAVA_INT, 36, Math.round(minH * scale));
                }
                return 0L;
            }
            case Win32.WM_SIZE -> {
                if (wp != Win32.SIZE_MINIMIZED) {
                    devW = Win32.loWord(lp);
                    devH = Win32.hiWord(lp);
                    updateState(wp == Win32.SIZE_MAXIMIZED, state.fullscreen(), state.active());
                    if (width() != lastW || height() != lastH) {
                        lastW = width();
                        lastH = height();
                        post(new PlatformEvent.Resized(lastW, lastH));
                    }
                    forceFrame();
                }
                return 0L;
            }
            case Win32.WM_DPICHANGED -> {
                scale = Win32.loWord(wp) / 96f;
                post(new PlatformEvent.ScaleChanged(scale));
                MemorySegment r = MemorySegment.ofAddress(lp).reinterpret(16);
                int[] s = Win32.rect(r, 0);
                Win32.setWindowPos(hwnd, Win32.NULL, s[0], s[1], s[2] - s[0], s[3] - s[1], Win32.SWP_NOZORDER | Win32.SWP_NOACTIVATE);
                forceFrame();
                return 0L;
            }
            case Win32.WM_ACTIVATE -> {
                updateState(state.maximized(), state.fullscreen(), Win32.loWord(wp) != 0);
                return null;
            }
            case Win32.WM_SETFOCUS -> { post(new PlatformEvent.FocusChanged(true)); return 0L; }
            case Win32.WM_KILLFOCUS -> { post(new PlatformEvent.FocusChanged(false)); return 0L; }
            case Win32.WM_ERASEBKGND -> { return 1L; }
            case Win32.WM_PAINT -> {
                try (Arena a = Arena.ofConfined()) {
                    MemorySegment ps = a.allocate(72, 8); // PAINTSTRUCT
                    MemorySegment dc = Win32.beginPaint(hwnd, ps);
                    if (pixels != null) Win32.present(hwnd, dc, pixels, pixW, pixH);
                    Win32.endPaint(hwnd, ps);
                }
                if (pixels == null || pixW != devW || pixH != devH) forceFrame();
                return 0L;
            }
            case Win32.WM_CLOSE -> { post(new PlatformEvent.CloseRequested()); return 0L; }
            case Win32.WM_SETTINGCHANGE -> {
                if (lp != 0 && "ImmersiveColorSet".equals(Win32.readWstr(MemorySegment.ofAddress(lp)))) platform.settingsChanged();
                return null;
            }

            // ---- mouse ----
            case Win32.WM_MOUSEMOVE -> {
                pointerMoved(Win32.loWordSigned(lp), Win32.hiWordSigned(lp), Win32.TME_LEAVE);
                return 0L;
            }
            case Win32.WM_NCMOUSEMOVE -> {
                int[] p = Win32.screenToClient(hwnd, Win32.loWordSigned(lp), Win32.hiWordSigned(lp));
                pointerMoved(p[0], p[1], Win32.TME_LEAVE | Win32.TME_NONCLIENT);
                return null;
            }
            case Win32.WM_MOUSELEAVE, Win32.WM_NCMOUSELEAVE -> {
                // Fired when moving between the client and the caption too; only report a real exit.
                int[] c = Win32.cursorPos();
                if (mouseInside && Win32.windowFromPoint(c[0], c[1]).address() != hwnd.address()) {
                    mouseInside = false;
                    post(new PlatformEvent.MouseExited());
                }
                return 0L;
            }
            case Win32.WM_LBUTTONDOWN, Win32.WM_LBUTTONUP -> { button(MouseButton.LEFT, msg == Win32.WM_LBUTTONDOWN, wp, lp); return 0L; }
            case Win32.WM_RBUTTONDOWN, Win32.WM_RBUTTONUP -> { button(MouseButton.RIGHT, msg == Win32.WM_RBUTTONDOWN, wp, lp); return 0L; }
            case Win32.WM_MBUTTONDOWN, Win32.WM_MBUTTONUP -> { button(MouseButton.MIDDLE, msg == Win32.WM_MBUTTONDOWN, wp, lp); return 0L; }
            case Win32.WM_XBUTTONDOWN, Win32.WM_XBUTTONUP -> {
                MouseButton b = Win32.hiWord(wp) == 1 ? MouseButton.BACK : MouseButton.FORWARD;
                button(b, msg == Win32.WM_XBUTTONDOWN, wp, lp);
                return 1L;
            }
            case Win32.WM_MOUSEWHEEL, Win32.WM_MOUSEHWHEEL -> {
                int delta = Win32.hiWordSigned(wp);
                int[] p = Win32.screenToClient(hwnd, Win32.loWordSigned(lp), Win32.hiWordSigned(lp));
                double x = p[0] / scale, y = p[1] / scale;
                double px = delta / 120.0 * SCROLL_PER_NOTCH;
                if (msg == Win32.WM_MOUSEWHEEL) { // Windows: positive = away from the user; Skui: positive = down
                    wheelAccY += delta;
                    int notches = wheelAccY / 120;
                    wheelAccY -= notches * 120;
                    post(new PlatformEvent.Scroll(x, y, 0, -px, 0, -notches, mods()));
                } else {
                    wheelAccX += delta;
                    int notches = wheelAccX / 120;
                    wheelAccX -= notches * 120;
                    post(new PlatformEvent.Scroll(x, y, px, 0, notches, 0, mods()));
                }
                return 0L;
            }

            // ---- keyboard ----
            case Win32.WM_KEYDOWN, Win32.WM_KEYUP, Win32.WM_SYSKEYDOWN, Win32.WM_SYSKEYUP -> {
                boolean down = msg == Win32.WM_KEYDOWN || msg == Win32.WM_SYSKEYDOWN;
                int vk = (int) (wp & 0xff);
                boolean extended = ((lp >> 24) & 1) != 0;
                int scan = (int) ((lp >> 16) & 0xff) | (extended ? 0x100 : 0);
                post(new PlatformEvent.Key(scan, keySym(vk, scan, extended), down, down && ((lp >> 30) & 1) != 0, mods()));
                if (msg == Win32.WM_SYSKEYDOWN && (vk == 0x73 || vk == 0x20)) return null; // Alt+F4, Alt+Space stay native
                return msg == Win32.WM_SYSKEYDOWN || msg == Win32.WM_SYSKEYUP ? 0L : null; // no Alt menu mode
            }
            case Win32.WM_SYSCHAR -> { return 0L; } // no beep for Alt+key
            case Win32.WM_CHAR -> {
                char ch = (char) wp;
                if (Character.isHighSurrogate(ch)) {
                    highSurrogate = ch;
                    return 0L;
                }
                String text;
                if (Character.isLowSurrogate(ch) && highSurrogate != 0) text = new String(new char[]{highSurrogate, ch});
                else text = String.valueOf(ch);
                highSurrogate = 0;
                if (ch >= 0x20 && ch != 0x7f) post(new PlatformEvent.TextInput(text));
                return 0L;
            }
            default -> { return null; }
        }
    }

    private int hitTest(double x, double y) {
        if (frame == null) return Win32.HTCLIENT;
        HitRegion r;
        try {
            r = frame.hitTester().hitTest(x, y);
        } catch (RuntimeException e) {
            return Win32.HTCLIENT;
        }
        if (r == null) return Win32.HTCLIENT;
        return switch (r) {
            case CAPTION -> Win32.HTCAPTION;
            case RESIZE_TOP -> Win32.HTTOP;
            case RESIZE_BOTTOM -> Win32.HTBOTTOM;
            case RESIZE_LEFT -> Win32.HTLEFT;
            case RESIZE_RIGHT -> Win32.HTRIGHT;
            case RESIZE_TOP_LEFT -> Win32.HTTOPLEFT;
            case RESIZE_TOP_RIGHT -> Win32.HTTOPRIGHT;
            case RESIZE_BOTTOM_LEFT -> Win32.HTBOTTOMLEFT;
            case RESIZE_BOTTOM_RIGHT -> Win32.HTBOTTOMRIGHT;
            // ponytail: frame buttons stay client (Skui draws and clicks them); returning HTMAXBUTTON would add
            // the Windows 11 snap-layout flyout but needs the NC button messages translated back
            default -> Win32.HTCLIENT;
        };
    }

    private void pointerMoved(int dx, int dy, int trackFlags) {
        Win32.trackMouseEvent(hwnd, trackFlags);
        double x = dx / scale, y = dy / scale;
        if (!mouseInside) {
            mouseInside = true;
            post(new PlatformEvent.MouseEntered(x, y));
        }
        post(new PlatformEvent.MouseMoved(x, y, mods()));
    }

    private void button(MouseButton b, boolean pressed, long wp, long lp) {
        if (pressed) { Win32.takeFocus(hwnd); Win32.setCapture(hwnd); }
        else if ((wp & 0x73) == 0) Win32.releaseCapture(); // no MK_*BUTTON left down
        post(new PlatformEvent.MouseButtonEvent(Win32.loWordSigned(lp) / scale, Win32.hiWordSigned(lp) / scale, b, pressed, mods()));
    }

    private static int mods() {
        int m = 0;
        if (Win32.getKeyState(0x10) < 0) m |= Mods.SHIFT;
        if (Win32.getKeyState(0x11) < 0) m |= Mods.CTRL;
        if (Win32.getKeyState(0x12) < 0) m |= Mods.ALT;
        if (Win32.getKeyState(0x5B) < 0 || Win32.getKeyState(0x5C) < 0) m |= Mods.META;
        if ((Win32.getKeyState(0x14) & 1) != 0) m |= Mods.CAPS_LOCK;
        if ((Win32.getKeyState(0x90) & 1) != 0) m |= Mods.NUM_LOCK;
        return m;
    }

    /** Maps a Windows virtual-key code onto the xkb keysyms {@link Keys} uses. */
    static int keySym(int vk, int scan, boolean extended) {
        int fixed = fixedKeySym(vk, scan, extended);
        if (fixed != 0) return fixed;
        int ch = Win32.mapVirtualKey(vk, 2) & 0x7fff; // MAPVK_VK_TO_CHAR: punctuation for the current layout
        return ch != 0 ? Character.toLowerCase(ch) : 0x01000000 | vk;
    }

    /** The layout-independent part of {@link #keySym}; 0 when the layout must decide. */
    static int fixedKeySym(int vk, int scan, boolean extended) {
        if (vk >= 'A' && vk <= 'Z') return vk + 32;
        if (vk >= '0' && vk <= '9') return vk;
        if (vk >= 0x60 && vk <= 0x69) return '0' + vk - 0x60; // numpad digits
        if (vk >= 0x70 && vk <= 0x7B) return Keys.F1 + vk - 0x70;
        return switch (vk) {
            case 0x08 -> Keys.BACKSPACE;
            case 0x09 -> Keys.TAB;
            case 0x0D -> extended ? Keys.KP_ENTER : Keys.ENTER;
            case 0x1B -> Keys.ESCAPE;
            case 0x20 -> Keys.SPACE;
            case 0x21 -> Keys.PAGE_UP;
            case 0x22 -> Keys.PAGE_DOWN;
            case 0x23 -> Keys.END;
            case 0x24 -> Keys.HOME;
            case 0x25 -> Keys.LEFT;
            case 0x26 -> Keys.UP;
            case 0x27 -> Keys.RIGHT;
            case 0x28 -> Keys.DOWN;
            case 0x2D -> Keys.INSERT;
            case 0x2E -> Keys.DELETE;
            case 0x5D -> Keys.MENU;
            case 0x10 -> (scan & 0xff) == 0x36 ? Keys.SHIFT_R : Keys.SHIFT_L;
            case 0x11 -> extended ? Keys.CONTROL_R : Keys.CONTROL_L;
            case 0x12 -> extended ? Keys.ALT_R : Keys.ALT_L;
            case 0x5B -> Keys.SUPER_L;
            case 0x5C -> Keys.SUPER_R;
            default -> 0;
        };
    }

    private void updateState(boolean maximized, boolean fullscreen, boolean active) {
        WindowState next = new WindowState(maximized, fullscreen, active, false, false, false, false, state.capabilities());
        if (!next.equals(state)) {
            state = next;
            post(new PlatformEvent.StateChanged(state));
            forceFrame();
        }
    }

    private void applyCursor() {
        Win32.setCursor(cursor == CursorShape.HIDDEN ? Win32.NULL : Win32.loadCursor(cursorId(cursor)));
    }

    private static int cursorId(CursorShape s) {
        return switch (s) {
            case TEXT -> 32513;                        // IDC_IBEAM
            case WAIT -> 32514;                        // IDC_WAIT
            case CROSSHAIR -> 32515;                   // IDC_CROSS
            case RESIZE_NW, RESIZE_SE -> 32642;        // IDC_SIZENWSE
            case RESIZE_NE, RESIZE_SW -> 32643;        // IDC_SIZENESW
            case RESIZE_E, RESIZE_W, RESIZE_COL -> 32644; // IDC_SIZEWE
            case RESIZE_N, RESIZE_S, RESIZE_ROW -> 32645; // IDC_SIZENS
            case MOVE, GRABBING -> 32646;              // IDC_SIZEALL
            case NOT_ALLOWED -> 32648;                 // IDC_NO
            case POINTER, GRAB -> 32649;               // IDC_HAND
            case PROGRESS -> 32650;                    // IDC_APPSTARTING
            default -> 32512;                          // IDC_ARROW
        };
    }

    // ---- frame scheduling --------------------------------------------------------------------

    @Override
    public void requestFrame() {
        frameWanted = true;
        scheduleDelivery();
    }

    private void forceFrame() { requestFrame(); }

    /** At most one frame per ~16 ms: the raster path has no vsync callback to pace it. */
    private void scheduleDelivery() {
        if (deliveryScheduled || closed) return;
        deliveryScheduled = true;
        long wait = lastPresentNanos + FRAME_INTERVAL_NS - System.nanoTime();
        Runnable deliver = () -> {
            deliveryScheduled = false;
            if (frameWanted && !closed) {
                frameWanted = false;
                listener.onEvent(this, new PlatformEvent.FrameRequested(System.nanoTime()));
            }
        };
        if (wait <= 0) platform.defer(deliver);
        else platform.schedule(wait / 1_000_000 + 1, deliver);
    }

    // ---- SurfaceTarget.Raster ----------------------------------------------------------------

    @Override
    public MemorySegment acquire(int dw, int dh) {
        if (pixels == null || pixW != dw || pixH != dh) {
            if (pixelArena != null) pixelArena.close();
            pixelArena = Arena.ofConfined();
            pixels = pixelArena.allocate((long) dw * dh * 4, 16);
            pixW = dw;
            pixH = dh;
        }
        return pixels;
    }

    @Override public int rowBytes() { return pixW * 4; }

    @Override public PixelFormat format() { return PixelFormat.BGRA_8888; }

    @Override
    public void present() {
        if (closed || pixels == null) return;
        MemorySegment dc = Win32.getDC(hwnd);
        try {
            Win32.present(hwnd, dc, pixels, pixW, pixH);
        } finally {
            Win32.releaseDC(hwnd, dc);
        }
        lastPresentNanos = System.nanoTime();
    }

    // ---- NativeWindow --------------------------------------------------------------------------

    @Override public int width() { return Math.max(1, Math.round(devW / scale)); }
    @Override public int height() { return Math.max(1, Math.round(devH / scale)); }
    @Override public float scale() { return scale; }
    @Override public void setTitle(String title) { Win32.setWindowText(hwnd, title); }
    @Override public SurfaceTarget surfaceTarget() { return this; }
    @Override public long handle() { return hwnd.address(); }
    @Override public Insets frameMargins() { return Insets.ZERO; }
    @Override public WindowState state() { return state; }

    @Override
    public void setFrame(FrameConfig config) {
        this.frame = config;
        requestFrame();
    }

    @Override
    public void show() {
        if (!shownOnce) {
            shownOnce = true;
            if (parent != null) centerOver(parent);
            // Draw before the window appears, so it never flashes an empty frame.
            frameWanted = false;
            listener.onEvent(this, new PlatformEvent.FrameRequested(System.nanoTime()));
        }
        Win32.showWindow(hwnd, Win32.SW_SHOWNORMAL);
    }

    private void centerOver(Win32Window p) {
        int[] pr = Win32.windowRect(p.hwnd), r = Win32.windowRect(hwnd);
        int w = r[2] - r[0], h = r[3] - r[1];
        int x = pr[0] + (pr[2] - pr[0] - w) / 2, y = pr[1] + (pr[3] - pr[1] - h) / 2;
        Win32.setWindowPos(hwnd, Win32.NULL, x, y, 0, 0, Win32.SWP_NOSIZE | Win32.SWP_NOZORDER | Win32.SWP_NOACTIVATE);
    }

    @Override public void hide() { Win32.showWindow(hwnd, Win32.SW_HIDE); }

    @Override
    public void setCursor(CursorShape cursor) {
        if (this.cursor == cursor) return;
        this.cursor = cursor;
        if (mouseInside && lastHit == Win32.HTCLIENT) applyCursor();
    }

    @Override
    public void beginMove() { startNonClientDrag(Win32.HTCAPTION); }

    @Override
    public void beginResize(ResizeEdge edge) {
        startNonClientDrag(switch (edge) {
            case TOP -> Win32.HTTOP;
            case BOTTOM -> Win32.HTBOTTOM;
            case LEFT -> Win32.HTLEFT;
            case RIGHT -> Win32.HTRIGHT;
            case TOP_LEFT -> Win32.HTTOPLEFT;
            case TOP_RIGHT -> Win32.HTTOPRIGHT;
            case BOTTOM_LEFT -> Win32.HTBOTTOMLEFT;
            case BOTTOM_RIGHT -> Win32.HTBOTTOMRIGHT;
        });
    }

    /** Hands the current press to Windows' own move/resize loop. */
    private void startNonClientDrag(int hit) {
        int[] c = Win32.cursorPos();
        Win32.releaseCapture();
        Win32.postMessage(hwnd, Win32.WM_NCLBUTTONDOWN, hit, (c[0] & 0xffffL) | ((c[1] & 0xffffL) << 16));
    }

    @Override
    public void showWindowMenu(int x, int y) {
        int[] s = Win32.clientToScreen(hwnd, Math.round(x * scale), Math.round(y * scale));
        int cmd = Win32.trackSystemMenu(hwnd, s[0], s[1]);
        if (cmd != 0) Win32.postMessage(hwnd, Win32.WM_SYSCOMMAND, cmd, 0);
    }

    @Override
    public void setMaximized(boolean maximized) { Win32.showWindow(hwnd, maximized ? Win32.SW_MAXIMIZE : Win32.SW_RESTORE); }

    @Override
    public void setFullscreen(boolean fullscreen) {
        if (fullscreen == state.fullscreen()) return;
        if (fullscreen) {
            restoreRect = Win32.windowRect(hwnd);
            restoreStyle = Win32.getWindowLongPtr(hwnd, Win32.GWL_STYLE);
            int[] m = Win32.monitorRects(hwnd)[0];
            updateState(state.maximized(), true, state.active());
            Win32.setWindowLongPtr(hwnd, Win32.GWL_STYLE, (Win32.WS_POPUP | Win32.WS_VISIBLE) & 0xffffffffL);
            Win32.setWindowPos(hwnd, Win32.NULL, m[0], m[1], m[2] - m[0], m[3] - m[1], Win32.SWP_NOZORDER | Win32.SWP_FRAMECHANGED);
        } else {
            updateState(state.maximized(), false, state.active());
            Win32.setWindowLongPtr(hwnd, Win32.GWL_STYLE, restoreStyle);
            int[] r = restoreRect;
            Win32.setWindowPos(hwnd, Win32.NULL, r[0], r[1], r[2] - r[0], r[3] - r[1], Win32.SWP_NOZORDER | Win32.SWP_FRAMECHANGED);
        }
    }

    @Override public void minimize() { Win32.showWindow(hwnd, Win32.SW_MINIMIZE); }

    @Override
    public void setParent(NativeWindow parent) {
        this.parent = parent instanceof Win32Window w ? w : null;
        // GWLP_HWNDPARENT on a top-level window sets its owner: it stays above the owner and minimizes with it.
        Win32.setWindowLongPtr(hwnd, Win32.GWLP_HWNDPARENT, this.parent == null ? 0 : this.parent.hwnd.address());
    }

    @Override
    public void setMinimumSize(int width, int height) {
        if (!spec.resizable()) return;
        minW = Math.max(1, width);
        minH = Math.max(1, height);
    }

    // ponytail: one image for both sizes, Windows scales it; pass several sizes if small icons look soft
    @Override
    public void setIcon(int size, byte[] bgra) {
        MemorySegment next = Win32.createIcon(size, bgra);
        if (next.equals(Win32.NULL)) return;
        Win32.sendMessage(hwnd, WM_SETICON, ICON_BIG, next.address());
        Win32.sendMessage(hwnd, WM_SETICON, ICON_SMALL, next.address());
        if (icon != null) Win32.destroyIcon(icon);
        icon = next;
    }

    private static final int WM_SETICON = 0x80, ICON_SMALL = 0, ICON_BIG = 1;
    private MemorySegment icon;
    /** DWM rounds this window's corners (Windows 11): Skui paints them square underneath. */
    private boolean systemRoundsCorners;

    @Override public boolean systemRoundsCorners() { return systemRoundsCorners; }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        platform.windows.remove(hwnd.address());
        Win32.destroyWindow(hwnd);
        if (icon != null) Win32.destroyIcon(icon);
        icon = null;
        if (pixelArena != null) pixelArena.close();
        pixelArena = null;
        pixels = null;
    }
}
