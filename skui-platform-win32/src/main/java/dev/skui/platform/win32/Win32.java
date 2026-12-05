package dev.skui.platform.win32;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;

import static java.lang.foreign.ValueLayout.*;

/** The Win32 calls the backend needs, as FFM downcalls. All on 64-bit Windows (LP64: long = 64-bit handles). */
final class Win32 {
    private Win32() {}

    private static final Linker LINKER = Linker.nativeLinker();
    static final Arena GLOBAL = Arena.global();
    private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32", GLOBAL);
    private static final SymbolLookup GDI32 = SymbolLookup.libraryLookup("gdi32", GLOBAL);
    private static final SymbolLookup KERNEL32 = SymbolLookup.libraryLookup("kernel32", GLOBAL);
    private static final SymbolLookup DWMAPI = SymbolLookup.libraryLookup("dwmapi", GLOBAL);
    private static final SymbolLookup ADVAPI32 = SymbolLookup.libraryLookup("advapi32", GLOBAL);

    static final MemorySegment NULL = MemorySegment.NULL;

    // ---- messages -------------------------------------------------------------------------------
    static final int WM_DESTROY = 0x02, WM_SIZE = 0x05, WM_ACTIVATE = 0x06, WM_SETFOCUS = 0x07, WM_KILLFOCUS = 0x08,
            WM_PAINT = 0x0F, WM_CLOSE = 0x10, WM_ERASEBKGND = 0x14, WM_SETTINGCHANGE = 0x1A, WM_SETCURSOR = 0x20,
            WM_GETMINMAXINFO = 0x24, WM_NCCALCSIZE = 0x83, WM_NCHITTEST = 0x84, WM_NCMOUSEMOVE = 0xA0,
            WM_NCLBUTTONDOWN = 0xA1, WM_KEYDOWN = 0x100, WM_KEYUP = 0x101, WM_CHAR = 0x102, WM_SYSKEYDOWN = 0x104,
            WM_SYSKEYUP = 0x105, WM_SYSCHAR = 0x106, WM_SYSCOMMAND = 0x112, WM_TIMER = 0x113, WM_MOUSEMOVE = 0x200,
            WM_LBUTTONDOWN = 0x201, WM_LBUTTONUP = 0x202, WM_RBUTTONDOWN = 0x204, WM_RBUTTONUP = 0x205,
            WM_MBUTTONDOWN = 0x207, WM_MBUTTONUP = 0x208, WM_MOUSEWHEEL = 0x20A, WM_XBUTTONDOWN = 0x20B,
            WM_XBUTTONUP = 0x20C, WM_MOUSEHWHEEL = 0x20E, WM_NCMOUSELEAVE = 0x2A2, WM_MOUSELEAVE = 0x2A3,
            WM_DPICHANGED = 0x2E0, WM_APP = 0x8000;

    static final int HTNOWHERE = 0, HTCLIENT = 1, HTCAPTION = 2, HTLEFT = 10, HTRIGHT = 11, HTTOP = 12,
            HTTOPLEFT = 13, HTTOPRIGHT = 14, HTBOTTOM = 15, HTBOTTOMLEFT = 16, HTBOTTOMRIGHT = 17;

    static final int WS_POPUP = 0x80000000, WS_VISIBLE = 0x10000000, WS_CAPTION = 0x00C00000,
            WS_SYSMENU = 0x00080000, WS_THICKFRAME = 0x00040000, WS_MINIMIZEBOX = 0x00020000,
            WS_MAXIMIZEBOX = 0x00010000, WS_CLIPCHILDREN = 0x02000000;
    static final int CW_USEDEFAULT = 0x80000000;
    static final int SW_HIDE = 0, SW_SHOWNORMAL = 1, SW_MAXIMIZE = 3, SW_MINIMIZE = 6, SW_RESTORE = 9;
    static final int SWP_NOSIZE = 0x1, SWP_NOMOVE = 0x2, SWP_NOZORDER = 0x4, SWP_NOACTIVATE = 0x10,
            SWP_FRAMECHANGED = 0x20;
    static final int GWL_STYLE = -16, GWLP_HWNDPARENT = -8;
    static final int SIZE_MINIMIZED = 1, SIZE_MAXIMIZED = 2;
    static final int TME_LEAVE = 0x2, TME_NONCLIENT = 0x10;
    static final int SM_CXFRAME = 32, SM_CYFRAME = 33, SM_CXPADDEDBORDER = 92;
    static final int CF_UNICODETEXT = 13, GMEM_MOVEABLE = 2;

    // ---- downcalls ------------------------------------------------------------------------------
    private static MethodHandle fn(SymbolLookup lib, String name, MemoryLayout ret, MemoryLayout... args) {
        MemorySegment addr = lib.find(name).orElseThrow(() -> new UnsatisfiedLinkError(name));
        return LINKER.downcallHandle(addr, ret == null ? FunctionDescriptor.ofVoid(args) : FunctionDescriptor.of(ret, args));
    }

    // ponytail: invokeWithArguments boxes every call; switch to invokeExact if profiling ever shows it
    private static Object call(MethodHandle h, Object... a) {
        try {
            return h.invokeWithArguments(a);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private static final MethodHandle
            RegisterClassExW = fn(USER32, "RegisterClassExW", JAVA_SHORT, ADDRESS),
            CreateWindowExW = fn(USER32, "CreateWindowExW", ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT,
                    JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS),
            DefWindowProcW = fn(USER32, "DefWindowProcW", JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG),
            DestroyWindow = fn(USER32, "DestroyWindow", JAVA_INT, ADDRESS),
            ShowWindow = fn(USER32, "ShowWindow", JAVA_INT, ADDRESS, JAVA_INT),
            GetMessageW = fn(USER32, "GetMessageW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT),
            TranslateMessage = fn(USER32, "TranslateMessage", JAVA_INT, ADDRESS),
            DispatchMessageW = fn(USER32, "DispatchMessageW", JAVA_LONG, ADDRESS),
            PostMessageW = fn(USER32, "PostMessageW", JAVA_INT, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG),
            SendMessageW = fn(USER32, "SendMessageW", JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG),
            SetWindowTextW = fn(USER32, "SetWindowTextW", JAVA_INT, ADDRESS, ADDRESS),
            SetWindowPos = fn(USER32, "SetWindowPos", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT),
            GetWindowRect = fn(USER32, "GetWindowRect", JAVA_INT, ADDRESS, ADDRESS),
            GetClientRect = fn(USER32, "GetClientRect", JAVA_INT, ADDRESS, ADDRESS),
            GetDC = fn(USER32, "GetDC", ADDRESS, ADDRESS),
            ReleaseDC = fn(USER32, "ReleaseDC", JAVA_INT, ADDRESS, ADDRESS),
            BeginPaint = fn(USER32, "BeginPaint", ADDRESS, ADDRESS, ADDRESS),
            EndPaint = fn(USER32, "EndPaint", JAVA_INT, ADDRESS, ADDRESS),
            SetCursor = fn(USER32, "SetCursor", ADDRESS, ADDRESS),
            LoadCursorW = fn(USER32, "LoadCursorW", ADDRESS, ADDRESS, ADDRESS),
            SetCapture = fn(USER32, "SetCapture", ADDRESS, ADDRESS),
            SetFocus = fn(USER32, "SetFocus", ADDRESS, ADDRESS),
            GetFocus = fn(USER32, "GetFocus", ADDRESS),
            ReleaseCapture = fn(USER32, "ReleaseCapture", JAVA_INT),
            TrackMouseEvent = fn(USER32, "TrackMouseEvent", JAVA_INT, ADDRESS),
            ScreenToClient = fn(USER32, "ScreenToClient", JAVA_INT, ADDRESS, ADDRESS),
            ClientToScreen = fn(USER32, "ClientToScreen", JAVA_INT, ADDRESS, ADDRESS),
            GetCursorPos = fn(USER32, "GetCursorPos", JAVA_INT, ADDRESS),
            WindowFromPoint = fn(USER32, "WindowFromPoint", ADDRESS, JAVA_LONG),
            GetKeyState = fn(USER32, "GetKeyState", JAVA_SHORT, JAVA_INT),
            MapVirtualKeyW = fn(USER32, "MapVirtualKeyW", JAVA_INT, JAVA_INT, JAVA_INT),
            IsZoomed = fn(USER32, "IsZoomed", JAVA_INT, ADDRESS),
            SetTimer = fn(USER32, "SetTimer", JAVA_LONG, ADDRESS, JAVA_LONG, JAVA_INT, ADDRESS),
            KillTimer = fn(USER32, "KillTimer", JAVA_INT, ADDRESS, JAVA_LONG),
            GetDpiForWindow = fn(USER32, "GetDpiForWindow", JAVA_INT, ADDRESS),
            SetProcessDpiAwarenessContext = fn(USER32, "SetProcessDpiAwarenessContext", JAVA_INT, ADDRESS),
            GetSystemMetricsForDpi = fn(USER32, "GetSystemMetricsForDpi", JAVA_INT, JAVA_INT, JAVA_INT),
            MonitorFromWindow = fn(USER32, "MonitorFromWindow", ADDRESS, ADDRESS, JAVA_INT),
            GetMonitorInfoW = fn(USER32, "GetMonitorInfoW", JAVA_INT, ADDRESS, ADDRESS),
            SetWindowLongPtrW = fn(USER32, "SetWindowLongPtrW", JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG),
            GetWindowLongPtrW = fn(USER32, "GetWindowLongPtrW", JAVA_LONG, ADDRESS, JAVA_INT),
            GetSystemMenu = fn(USER32, "GetSystemMenu", ADDRESS, ADDRESS, JAVA_INT),
            TrackPopupMenu = fn(USER32, "TrackPopupMenu", JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS),
            OpenClipboard = fn(USER32, "OpenClipboard", JAVA_INT, ADDRESS),
            CloseClipboard = fn(USER32, "CloseClipboard", JAVA_INT),
            EmptyClipboard = fn(USER32, "EmptyClipboard", JAVA_INT),
            GetClipboardData = fn(USER32, "GetClipboardData", ADDRESS, JAVA_INT),
            SetClipboardData = fn(USER32, "SetClipboardData", ADDRESS, JAVA_INT, ADDRESS),
            IsClipboardFormatAvailable = fn(USER32, "IsClipboardFormatAvailable", JAVA_INT, JAVA_INT),
            SetDIBitsToDevice = fn(GDI32, "SetDIBitsToDevice", JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT,
                    JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT),
            CreateDIBSection = fn(GDI32, "CreateDIBSection", ADDRESS, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT),
            CreateBitmap = fn(GDI32, "CreateBitmap", ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS),
            DeleteObject = fn(GDI32, "DeleteObject", JAVA_INT, ADDRESS),
            CreateIconIndirect = fn(USER32, "CreateIconIndirect", ADDRESS, ADDRESS),
            DestroyIcon = fn(USER32, "DestroyIcon", JAVA_INT, ADDRESS),
            GetModuleHandleW = fn(KERNEL32, "GetModuleHandleW", ADDRESS, ADDRESS),
            GlobalAlloc = fn(KERNEL32, "GlobalAlloc", ADDRESS, JAVA_INT, JAVA_LONG),
            GlobalLock = fn(KERNEL32, "GlobalLock", ADDRESS, ADDRESS),
            GlobalUnlock = fn(KERNEL32, "GlobalUnlock", JAVA_INT, ADDRESS),
            GlobalFree = fn(KERNEL32, "GlobalFree", ADDRESS, ADDRESS),
            DwmExtendFrameIntoClientArea = fn(DWMAPI, "DwmExtendFrameIntoClientArea", JAVA_INT, ADDRESS, ADDRESS),
            DwmSetWindowAttribute = fn(DWMAPI, "DwmSetWindowAttribute", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT),
            RegGetValueW = fn(ADVAPI32, "RegGetValueW", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS);

    static MemorySegment wstr(Arena a, String s) { return a.allocateFrom(s, StandardCharsets.UTF_16LE); }

    static String readWstr(MemorySegment p) {
        return p.equals(NULL) ? null : p.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE);
    }

    static short registerClassEx(MemorySegment wc) { return (short) call(RegisterClassExW, wc); }

    static MemorySegment createWindowEx(int exStyle, MemorySegment cls, MemorySegment title, int style, int x, int y,
                                        int w, int h, MemorySegment parent, MemorySegment instance) {
        return (MemorySegment) call(CreateWindowExW, exStyle, cls, title, style, x, y, w, h, parent, NULL, instance, NULL);
    }

    static long defWindowProc(MemorySegment hwnd, int msg, long wp, long lp) { return (long) call(DefWindowProcW, hwnd, msg, wp, lp); }
    static void destroyWindow(MemorySegment hwnd) { call(DestroyWindow, hwnd); }
    static void showWindow(MemorySegment hwnd, int cmd) { call(ShowWindow, hwnd, cmd); }
    static int getMessage(MemorySegment msg) { return (int) call(GetMessageW, msg, NULL, 0, 0); }
    static void translateMessage(MemorySegment msg) { call(TranslateMessage, msg); }
    static void dispatchMessage(MemorySegment msg) { call(DispatchMessageW, msg); }
    static void postMessage(MemorySegment hwnd, int msg, long wp, long lp) { call(PostMessageW, hwnd, msg, wp, lp); }
    static long sendMessage(MemorySegment hwnd, int msg, long wp, long lp) { return (long) call(SendMessageW, hwnd, msg, wp, lp); }

    static void setWindowText(MemorySegment hwnd, String s) {
        try (Arena a = Arena.ofConfined()) { call(SetWindowTextW, hwnd, wstr(a, s)); }
    }

    static void setWindowPos(MemorySegment hwnd, MemorySegment after, int x, int y, int w, int h, int flags) {
        call(SetWindowPos, hwnd, after, x, y, w, h, flags);
    }

    /** Window rectangle in screen coordinates: {left, top, right, bottom}. */
    static int[] windowRect(MemorySegment hwnd) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment r = a.allocate(16, 4);
            call(GetWindowRect, hwnd, r);
            return rect(r, 0);
        }
    }

    static int[] clientRect(MemorySegment hwnd) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment r = a.allocate(16, 4);
            call(GetClientRect, hwnd, r);
            return rect(r, 0);
        }
    }

    static int[] rect(MemorySegment s, long off) {
        return new int[]{s.get(JAVA_INT, off), s.get(JAVA_INT, off + 4), s.get(JAVA_INT, off + 8), s.get(JAVA_INT, off + 12)};
    }

    static MemorySegment getDC(MemorySegment hwnd) { return (MemorySegment) call(GetDC, hwnd); }
    static void releaseDC(MemorySegment hwnd, MemorySegment dc) { call(ReleaseDC, hwnd, dc); }
    static MemorySegment beginPaint(MemorySegment hwnd, MemorySegment ps) { return (MemorySegment) call(BeginPaint, hwnd, ps); }
    static void endPaint(MemorySegment hwnd, MemorySegment ps) { call(EndPaint, hwnd, ps); }
    static void setCursor(MemorySegment cursor) { call(SetCursor, cursor); }
    static MemorySegment loadCursor(int id) { return (MemorySegment) call(LoadCursorW, NULL, MemorySegment.ofAddress(id)); }
    static void setCapture(MemorySegment hwnd) { call(SetCapture, hwnd); }

    /** Takes the keyboard back from a child window (an embedded web view) unless the window already has it. */
    static void takeFocus(MemorySegment hwnd) {
        if (((MemorySegment) call(GetFocus)).address() != hwnd.address()) call(SetFocus, hwnd);
    }
    static void releaseCapture() { call(ReleaseCapture); }

    static void trackMouseEvent(MemorySegment hwnd, int flags) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment t = a.allocate(24, 8); // TRACKMOUSEEVENT
            t.set(JAVA_INT, 0, 24);
            t.set(JAVA_INT, 4, flags);
            t.set(ADDRESS, 8, hwnd);
            call(TrackMouseEvent, t);
        }
    }

    /** Screen → client (device pixels). */
    static int[] screenToClient(MemorySegment hwnd, int x, int y) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment p = a.allocate(8, 4);
            p.set(JAVA_INT, 0, x);
            p.set(JAVA_INT, 4, y);
            call(ScreenToClient, hwnd, p);
            return new int[]{p.get(JAVA_INT, 0), p.get(JAVA_INT, 4)};
        }
    }

    static int[] clientToScreen(MemorySegment hwnd, int x, int y) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment p = a.allocate(8, 4);
            p.set(JAVA_INT, 0, x);
            p.set(JAVA_INT, 4, y);
            call(ClientToScreen, hwnd, p);
            return new int[]{p.get(JAVA_INT, 0), p.get(JAVA_INT, 4)};
        }
    }

    static int[] cursorPos() {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment p = a.allocate(8, 4);
            call(GetCursorPos, p);
            return new int[]{p.get(JAVA_INT, 0), p.get(JAVA_INT, 4)};
        }
    }

    /** POINT passed by value: x in the low 32 bits, y in the high. */
    static MemorySegment windowFromPoint(int x, int y) {
        return (MemorySegment) call(WindowFromPoint, (x & 0xffffffffL) | ((long) y << 32));
    }

    static short getKeyState(int vk) { return (short) call(GetKeyState, vk); }
    static int mapVirtualKey(int code, int type) { return (int) call(MapVirtualKeyW, code, type); }
    static boolean isZoomed(MemorySegment hwnd) { return (int) call(IsZoomed, hwnd) != 0; }
    static void setTimer(MemorySegment hwnd, long id, int ms) { call(SetTimer, hwnd, id, ms, NULL); }
    static void killTimer(MemorySegment hwnd, long id) { call(KillTimer, hwnd, id); }
    static int dpiForWindow(MemorySegment hwnd) { return (int) call(GetDpiForWindow, hwnd); }

    static void setPerMonitorDpiAware() {
        call(SetProcessDpiAwarenessContext, MemorySegment.ofAddress(-4L)); // PER_MONITOR_AWARE_V2
    }

    static int systemMetricForDpi(int index, int dpi) { return (int) call(GetSystemMetricsForDpi, index, dpi); }

    /** {monitor rect, work rect}, each {left, top, right, bottom}, for the monitor nearest to the window. */
    static int[][] monitorRects(MemorySegment hwnd) {
        MemorySegment mon = (MemorySegment) call(MonitorFromWindow, hwnd, 2); // MONITOR_DEFAULTTONEAREST
        try (Arena a = Arena.ofConfined()) {
            MemorySegment mi = a.allocate(40, 4); // MONITORINFO
            mi.set(JAVA_INT, 0, 40);
            call(GetMonitorInfoW, mon, mi);
            return new int[][]{rect(mi, 4), rect(mi, 20)};
        }
    }

    static long setWindowLongPtr(MemorySegment hwnd, int index, long value) { return (long) call(SetWindowLongPtrW, hwnd, index, value); }
    static long getWindowLongPtr(MemorySegment hwnd, int index) { return (long) call(GetWindowLongPtrW, hwnd, index); }

    /** Shows the system window menu at a screen point and returns the chosen SC_* command (0 if none). */
    static int trackSystemMenu(MemorySegment hwnd, int x, int y) {
        MemorySegment menu = (MemorySegment) call(GetSystemMenu, hwnd, 0);
        return (int) call(TrackPopupMenu, menu, 0x100 | 0x2, x, y, 0, hwnd, NULL); // TPM_RETURNCMD | TPM_RIGHTBUTTON
    }

    static void present(MemorySegment hwnd, MemorySegment dc, MemorySegment pixels, int w, int h) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment bmi = a.allocate(44, 4); // BITMAPINFOHEADER + one (unused) colour
            bmi.set(JAVA_INT, 0, 40);
            bmi.set(JAVA_INT, 4, w);
            bmi.set(JAVA_INT, 8, -h); // negative: top-down rows, matching Skia
            bmi.set(JAVA_SHORT, 12, (short) 1);
            bmi.set(JAVA_SHORT, 14, (short) 32);
            call(SetDIBitsToDevice, dc, 0, 0, w, h, 0, 0, 0, h, pixels, bmi, 0);
        }
    }

    static MemorySegment moduleHandle() { return (MemorySegment) call(GetModuleHandleW, NULL); }

    /** An HICON from straight-alpha BGRA pixels, rows top to bottom; NULL on failure. Free with {@link #destroyIcon}. */
    static MemorySegment createIcon(int size, byte[] bgra) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment bmi = a.allocate(44, 4); // BITMAPINFOHEADER, bottom-up 32 bpp
            bmi.set(JAVA_INT, 0, 40);
            bmi.set(JAVA_INT, 4, size);
            bmi.set(JAVA_INT, 8, size);
            bmi.set(JAVA_SHORT, 12, (short) 1);
            bmi.set(JAVA_SHORT, 14, (short) 32);
            MemorySegment bitsOut = a.allocate(ADDRESS);
            MemorySegment color = (MemorySegment) call(CreateDIBSection, NULL, bmi, 0, bitsOut, NULL, 0);
            if (color.equals(NULL)) return NULL;
            MemorySegment bits = bitsOut.get(ADDRESS, 0).reinterpret((long) size * size * 4);
            int row = size * 4;
            for (int y = 0; y < size; y++) { // flip: the DIB is bottom-up
                MemorySegment.copy(MemorySegment.ofArray(bgra), (long) y * row, bits, (long) (size - 1 - y) * row, row);
            }
            MemorySegment mask = (MemorySegment) call(CreateBitmap, size, size, 1, 1, NULL); // unused: alpha decides
            MemorySegment info = a.allocate(32, 8); // ICONINFO
            info.set(JAVA_INT, 0, 1); // fIcon
            info.set(ADDRESS, 16, mask);
            info.set(ADDRESS, 24, color);
            MemorySegment icon = (MemorySegment) call(CreateIconIndirect, info);
            call(DeleteObject, color); // the icon keeps its own copies
            call(DeleteObject, mask);
            return icon;
        }
    }

    static void destroyIcon(MemorySegment icon) { call(DestroyIcon, icon); }

    /**
     * Lets DWM keep the drop shadow and Windows 11 rounded corners on a window without a native frame. Returns true
     * if the system rounds the corners (Windows 11), so the app must paint them square.
     */
    static boolean enableDwmFrame(MemorySegment hwnd) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment margins = a.allocate(16, 4);
            margins.set(JAVA_INT, 8, 1); // cyTopHeight = 1
            call(DwmExtendFrameIntoClientArea, hwnd, margins);
            MemorySegment pref = a.allocate(JAVA_INT);
            pref.set(JAVA_INT, 0, 2); // DWMWCP_ROUND
            boolean rounded = (int) call(DwmSetWindowAttribute, hwnd, 33, pref, 4) == 0; // DWMWA_WINDOW_CORNER_PREFERENCE: fails before Windows 11
            MemorySegment border = a.allocate(JAVA_INT);
            border.set(JAVA_INT, 0, 0xFFFFFFFE); // DWMWA_COLOR_NONE: no window border stroke, the shadow alone
            call(DwmSetWindowAttribute, hwnd, 34, border, 4); // DWMWA_BORDER_COLOR (Windows 11)
            return rounded;
        }
    }

    /** Reads an HKEY_CURRENT_USER DWORD, or returns {@code null}. */
    static Integer readUserDword(String subKey, String value) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment data = a.allocate(JAVA_INT), size = a.allocate(JAVA_INT);
            size.set(JAVA_INT, 0, 4);
            MemorySegment hkcu = MemorySegment.ofAddress(0xFFFFFFFF80000001L);
            int rc = (int) call(RegGetValueW, hkcu, wstr(a, subKey), wstr(a, value), 0x10, NULL, data, size); // RRF_RT_REG_DWORD
            return rc == 0 ? data.get(JAVA_INT, 0) : null;
        }
    }

    // ---- clipboard ------------------------------------------------------------------------------

    static String clipboardText(MemorySegment owner) {
        if ((int) call(IsClipboardFormatAvailable, CF_UNICODETEXT) == 0) return null;
        if (!openClipboard(owner)) return null;
        try {
            MemorySegment h = (MemorySegment) call(GetClipboardData, CF_UNICODETEXT);
            if (h.equals(NULL)) return null;
            MemorySegment p = (MemorySegment) call(GlobalLock, h);
            try {
                return readWstr(p);
            } finally {
                call(GlobalUnlock, h);
            }
        } finally {
            call(CloseClipboard);
        }
    }

    static void setClipboardText(MemorySegment owner, String text) {
        byte[] bytes = (text + "\0").getBytes(StandardCharsets.UTF_16LE);
        MemorySegment h = (MemorySegment) call(GlobalAlloc, GMEM_MOVEABLE, (long) bytes.length);
        MemorySegment p = ((MemorySegment) call(GlobalLock, h)).reinterpret(bytes.length);
        MemorySegment.copy(MemorySegment.ofArray(bytes), 0, p, 0, bytes.length);
        call(GlobalUnlock, h);
        if (!openClipboard(owner)) {
            call(GlobalFree, h);
            return;
        }
        try {
            call(EmptyClipboard);
            if (((MemorySegment) call(SetClipboardData, CF_UNICODETEXT, h)).equals(NULL)) call(GlobalFree, h);
        } finally {
            call(CloseClipboard);
        }
    }

    /** Another process may hold the clipboard for a moment, so retry briefly. */
    private static boolean openClipboard(MemorySegment owner) {
        for (int i = 0; i < 10; i++) {
            if ((int) call(OpenClipboard, owner) != 0) return true;
            try { Thread.sleep(5); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        }
        return false;
    }

    // ---- lParam helpers -------------------------------------------------------------------------
    static int loWordSigned(long v) { return (short) (v & 0xffff); }
    static int hiWordSigned(long v) { return (short) ((v >> 16) & 0xffff); }
    static int loWord(long v) { return (int) (v & 0xffff); }
    static int hiWord(long v) { return (int) ((v >> 16) & 0xffff); }
}
