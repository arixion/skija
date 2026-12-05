package dev.skui.terminal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * The screen of a VT100/xterm terminal: {@link #feed} it a program's output and read back rows of cells. Handles the
 * sequences shells and full-screen programs use: cursor movement, erasing, scroll regions, insert/delete, colours
 * (16, 256 and true colour), text attributes, the alternate screen, bracketed paste and status reports (answered
 * through the reply callback). Not thread-safe: callers synchronise on it.
 */
public final class TerminalScreen {
    /** Cell attributes. */
    public static final int BOLD = 1, DIM = 2, ITALIC = 4, UNDERLINE = 8, INVERSE = 16, STRIKE = 32, HIDDEN = 64;
    /** A colour is DEFAULT, a palette index 0..255, or {@code TRUE_COLOR | 0xRRGGBB}. */
    public static final int DEFAULT = -1, TRUE_COLOR = 0x1000000;
    public static final int MAX_SCROLLBACK = 5000;

    /** One line of cells. */
    public static final class Row {
        final int[] ch, fg, bg, attr;
        boolean wrapped;

        Row(int cols, int bgColor) {
            ch = new int[cols];
            fg = new int[cols];
            bg = new int[cols];
            attr = new int[cols];
            clear(0, cols, bgColor);
        }

        void clear(int from, int to, int bgColor) {
            Arrays.fill(ch, from, to, ' ');
            Arrays.fill(fg, from, to, DEFAULT);
            Arrays.fill(bg, from, to, bgColor);
            Arrays.fill(attr, from, to, 0);
        }

        Row resized(int cols) {
            Row r = new Row(cols, DEFAULT);
            int n = Math.min(cols, ch.length);
            System.arraycopy(ch, 0, r.ch, 0, n);
            System.arraycopy(fg, 0, r.fg, 0, n);
            System.arraycopy(bg, 0, r.bg, 0, n);
            System.arraycopy(attr, 0, r.attr, 0, n);
            r.wrapped = wrapped;
            return r;
        }

        public int length() { return ch.length; }
        public int ch(int x) { return ch[x]; }
        public int fg(int x) { return fg[x]; }
        public int bg(int x) { return bg[x]; }
        public int attr(int x) { return attr[x]; }
        /** True if the text runs on into the next row (it was wrapped, not ended by a newline). */
        public boolean wrapped() { return wrapped; }

        /** The row's text, without trailing blanks. */
        public String text() {
            int end = ch.length;
            while (end > 0 && ch[end - 1] == ' ') end--;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < end; i++) sb.appendCodePoint(ch[i]);
            return sb.toString();
        }
    }

    private enum State { GROUND, ESC, ESC_CHARSET, CSI, OSC, OSC_ESC, STRING, STRING_ESC }

    private int cols, rows;
    private Row[] main, alt, screen;
    private final ArrayDeque<Row> scrollback = new ArrayDeque<>();
    /** Lines that have left the top of the main screen, ever (selection anchors count from it). */
    private long scrolledOff;
    private int cx, cy, top, bottom;
    private boolean pendingWrap;
    private int fg = DEFAULT, bg = DEFAULT, attr;
    private int[] saved = {0, 0, DEFAULT, DEFAULT, 0}, savedMain;
    private boolean autowrap = true, cursorVisible = true, appCursorKeys, bracketedPaste, insertMode;
    private boolean[] tabs;
    private String title = "";
    private final Consumer<String> reply;

    private State state = State.GROUND;
    private final StringBuilder seq = new StringBuilder();
    private char highSurrogate;

    /** @param reply receives answers to status requests, to be written back to the program */
    public TerminalScreen(int cols, int rows, Consumer<String> reply) {
        this.reply = reply;
        this.cols = Math.max(1, cols);
        this.rows = Math.max(1, rows);
        main = blank(this.rows);
        alt = blank(this.rows);
        screen = main;
        top = 0;
        bottom = this.rows - 1;
        resetTabs();
    }

    private Row[] blank(int n) {
        Row[] r = new Row[n];
        for (int i = 0; i < n; i++) r[i] = new Row(cols, DEFAULT);
        return r;
    }

    private void resetTabs() {
        tabs = new boolean[cols];
        for (int i = 8; i < cols; i += 8) tabs[i] = true;
    }

    // ---- reading ---------------------------------------------------------------------------------

    public int cols() { return cols; }
    public int rows() { return rows; }
    public int cursorX() { return Math.min(cx, cols - 1); }
    public int cursorY() { return cy; }
    public boolean cursorVisible() { return cursorVisible; }
    public boolean appCursorKeys() { return appCursorKeys; }
    public boolean bracketedPaste() { return bracketedPaste; }
    public boolean altScreen() { return screen == alt; }
    /** The window title the program set (OSC 0/2), or "". */
    public String title() { return title; }
    public int scrollbackSize() { return screen == alt ? 0 : scrollback.size(); }
    public long scrolledOff() { return scrolledOff; }

    /** A row: 0..rows-1 on screen, negative for scrollback (-1 is the newest line above the screen). */
    public Row row(int index) {
        if (index >= 0) return screen[index];
        int fromEnd = -index;
        if (screen == alt || fromEnd > scrollback.size()) return null;
        // ponytail: walks the deque; fine for a screenful per paint, an indexed ring buffer if it shows in profiles
        java.util.Iterator<Row> it = scrollback.descendingIterator();
        Row r = null;
        for (int i = 0; i < fromEnd; i++) r = it.next();
        return r;
    }

    /**
     * Text between two positions given as (line, column), lines counted like {@link #row(int)}; wrapped rows are
     * joined, others end with a newline.
     */
    public String text(int line0, int col0, int line1, int col1) {
        if (line1 < line0 || line1 == line0 && col1 < col0) { int l = line0, c = col0; line0 = line1; col0 = col1; line1 = l; col1 = c; }
        StringBuilder sb = new StringBuilder();
        for (int l = line0; l <= line1; l++) {
            Row r = row(l);
            if (r == null) continue;
            int from = l == line0 ? Math.min(col0, r.length()) : 0, to = l == line1 ? Math.min(col1, r.length()) : r.length();
            StringBuilder part = new StringBuilder();
            for (int x = from; x < to; x++) part.appendCodePoint(r.ch[x]);
            String s = part.toString();
            if (!r.wrapped || l == line1) s = s.stripTrailing(); // blanks past the text aren't part of it
            if (l < line1 && !r.wrapped) s += "\n";
            sb.append(s);
        }
        return sb.toString();
    }

    // ---- size ------------------------------------------------------------------------------------

    /** Changes the size. Lines are not re-wrapped; rows that no longer fit above the cursor go to scrollback. */
    public void resize(int newCols, int newRows) {
        newCols = Math.max(1, newCols);
        newRows = Math.max(1, newRows);
        if (newCols == cols && newRows == rows) return;
        int shift = Math.max(0, cy - newRows + 1);
        boolean onAlt = screen == alt;
        if (!onAlt) {
            for (int i = 0; i < shift; i++) pushScrollback(main[i]);
        }
        main = resizedRows(main, onAlt ? 0 : shift, newCols, newRows);
        alt = resizedRows(alt, onAlt ? shift : 0, newCols, newRows);
        screen = onAlt ? alt : main;
        cols = newCols;
        rows = newRows;
        cy -= shift;
        cx = Math.min(cx, cols - 1);
        cy = Math.clamp(cy, 0, rows - 1);
        top = 0;
        bottom = rows - 1;
        pendingWrap = false;
        resetTabs();
    }

    private Row[] resizedRows(Row[] old, int shift, int newCols, int newRows) {
        Row[] r = new Row[newRows];
        for (int i = 0; i < newRows; i++) {
            int src = i + shift;
            r[i] = src < old.length ? old[src].resized(newCols) : new Row(newCols, DEFAULT);
        }
        return r;
    }

    private void pushScrollback(Row r) {
        scrollback.addLast(r);
        scrolledOff++;
        while (scrollback.size() > MAX_SCROLLBACK) scrollback.removeFirst();
    }

    // ---- input -----------------------------------------------------------------------------------

    /** Feeds output from the program. */
    public void feed(CharSequence s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c)) { highSurrogate = c; continue; }
            int cp = c;
            if (Character.isLowSurrogate(c) && highSurrogate != 0) cp = Character.toCodePoint(highSurrogate, c);
            highSurrogate = 0;
            accept(cp);
        }
    }

    private void accept(int c) {
        switch (state) {
            case GROUND -> ground(c);
            case ESC -> escape(c);
            case ESC_CHARSET -> state = State.GROUND; // the charset itself: only UTF-8 is used
            case CSI -> {
                if (c >= 0x40 && c <= 0x7e) { csi((char) c); state = State.GROUND; }
                else if (c == 0x1b) { state = State.ESC; }
                else if (c == 0x18 || c == 0x1a) { state = State.GROUND; }
                else if (c >= 0x20) seq.append((char) c);
                else control(c); // C0 controls act even inside a sequence
            }
            case OSC -> {
                if (c == 0x07) { osc(); state = State.GROUND; }
                else if (c == 0x1b) state = State.OSC_ESC;
                else seq.appendCodePoint(c);
            }
            case OSC_ESC -> { if (c == '\\') osc(); state = State.GROUND; }
            case STRING -> { if (c == 0x1b) state = State.STRING_ESC; else if (c == 0x07) state = State.GROUND; }
            case STRING_ESC -> state = c == '\\' ? State.GROUND : State.STRING;
        }
    }

    private void ground(int c) {
        if (c == 0x1b) { state = State.ESC; return; }
        if (c < 0x20 || c == 0x7f) { control(c); return; }
        put(c);
    }

    private void control(int c) {
        switch (c) {
            case 0x08 -> { if (cx > 0) cx = Math.min(cx, cols - 1) - 1; pendingWrap = false; }
            case 0x09 -> {
                int x = Math.min(cx, cols - 1) + 1;
                while (x < cols - 1 && !tabs[x]) x++;
                cx = Math.min(x, cols - 1);
                pendingWrap = false;
            }
            case 0x0a, 0x0b, 0x0c -> { lineFeed(); pendingWrap = false; }
            case 0x0d -> { cx = 0; pendingWrap = false; }
            default -> {} // BEL, SO/SI and the rest: nothing to draw
        }
    }

    private void escape(int c) {
        state = State.GROUND;
        switch (c) {
            case '[' -> { seq.setLength(0); state = State.CSI; }
            case ']' -> { seq.setLength(0); state = State.OSC; }
            case 'P', 'X', '^', '_' -> state = State.STRING; // DCS, SOS, PM, APC: skipped
            case '(', ')', '*', '+', '#', '%' -> state = State.ESC_CHARSET;
            case '7' -> saveCursor();
            case '8' -> restoreCursor();
            case 'D' -> { lineFeed(); pendingWrap = false; }
            case 'E' -> { cx = 0; lineFeed(); pendingWrap = false; }
            case 'M' -> { reverseIndex(); pendingWrap = false; }
            case 'H' -> { if (cx < cols) tabs[cx] = true; }
            case 'c' -> reset();
            default -> {} // keypad modes and others
        }
    }

    private void put(int c) {
        if (pendingWrap && autowrap) {
            screen[cy].wrapped = true;
            cx = 0;
            lineFeed();
        }
        pendingWrap = false;
        Row r = screen[cy];
        if (insertMode) shiftRight(r, cx, 1);
        // ponytail: every character takes one cell; wide (CJK, emoji) cells if double-width text matters
        r.ch[cx] = c;
        r.fg[cx] = fg;
        r.bg[cx] = bg;
        r.attr[cx] = attr;
        if (cx == cols - 1) pendingWrap = true;
        else cx++;
    }

    private void lineFeed() {
        if (cy == bottom) scrollUp(1);
        else if (cy < rows - 1) cy++;
    }

    private void reverseIndex() {
        if (cy == top) scrollDown(1);
        else if (cy > 0) cy--;
    }

    private void scrollUp(int n) {
        for (int k = 0; k < n; k++) {
            Row gone = screen[top];
            if (screen == main && top == 0) pushScrollback(gone);
            System.arraycopy(screen, top + 1, screen, top, bottom - top);
            screen[bottom] = new Row(cols, bg);
        }
    }

    private void scrollDown(int n) {
        for (int k = 0; k < n; k++) {
            System.arraycopy(screen, top, screen, top + 1, bottom - top);
            screen[top] = new Row(cols, bg);
        }
    }

    private static void shiftRight(Row r, int at, int n) {
        int len = r.ch.length;
        if (at >= len) return;
        n = Math.min(n, len - at);
        System.arraycopy(r.ch, at, r.ch, at + n, len - at - n);
        System.arraycopy(r.fg, at, r.fg, at + n, len - at - n);
        System.arraycopy(r.bg, at, r.bg, at + n, len - at - n);
        System.arraycopy(r.attr, at, r.attr, at + n, len - at - n);
    }

    private void saveCursor() { saved = new int[]{cx, cy, fg, bg, attr}; }

    private void restoreCursor() {
        cx = Math.min(saved[0], cols - 1);
        cy = Math.min(saved[1], rows - 1);
        fg = saved[2];
        bg = saved[3];
        attr = saved[4];
        pendingWrap = false;
    }

    private void reset() {
        screen = main;
        for (Row r : main) r.clear(0, cols, DEFAULT);
        cx = cy = 0;
        top = 0;
        bottom = rows - 1;
        fg = bg = DEFAULT;
        attr = 0;
        autowrap = cursorVisible = true;
        appCursorKeys = bracketedPaste = insertMode = pendingWrap = false;
        resetTabs();
    }

    // ---- CSI -------------------------------------------------------------------------------------

    private void csi(char f) {
        String s = seq.toString();
        char mark = !s.isEmpty() && "?>=<".indexOf(s.charAt(0)) >= 0 ? s.charAt(0) : 0;
        if (mark != 0) s = s.substring(1);
        String inter = "";
        int cut = s.length();
        while (cut > 0 && s.charAt(cut - 1) >= 0x20 && s.charAt(cut - 1) <= 0x2f) cut--;
        inter = s.substring(cut);
        s = s.substring(0, cut);
        int[] p = params(s);
        if (!inter.isEmpty()) return; // cursor style (SP q) and other rarities
        if (mark == '?') { if (f == 'h' || f == 'l') privateModes(p, f == 'h'); return; }
        if (mark != 0) { if (f == 'c' && mark == '>') reply.accept("\u001b[>0;10;1c"); return; }
        int a = p.length > 0 ? p[0] : 0;
        int n = Math.max(1, a);
        switch (f) {
            case '@' -> { shiftRight(screen[cy], Math.min(cx, cols - 1), n); screen[cy].clear(Math.min(cx, cols - 1), Math.min(cols, Math.min(cx, cols - 1) + n), bg); }
            case 'A' -> moveTo(cx, Math.max(cy - n, cy >= top ? top : 0));
            case 'B', 'e' -> moveTo(cx, Math.min(cy + n, cy <= bottom ? bottom : rows - 1));
            case 'C', 'a' -> moveTo(cx + n, cy);
            case 'D' -> moveTo(Math.min(cx, cols - 1) - n, cy);
            case 'E' -> moveTo(0, Math.min(cy + n, bottom));
            case 'F' -> moveTo(0, Math.max(cy - n, top));
            case 'G', '`' -> moveTo(n - 1, cy);
            case 'H', 'f' -> moveTo((p.length > 1 ? Math.max(1, p[1]) : 1) - 1, n - 1);
            case 'd' -> moveTo(cx, n - 1);
            case 'J' -> eraseDisplay(a);
            case 'K' -> eraseLine(a);
            case 'L' -> { if (cy >= top && cy <= bottom) { int t = top; top = cy; scrollDown(Math.min(n, bottom - cy + 1)); top = t; cx = 0; } }
            case 'M' -> { if (cy >= top && cy <= bottom) { int t = top; top = cy; scrollUpNoHistory(Math.min(n, bottom - cy + 1)); top = t; cx = 0; } }
            case 'P' -> deleteChars(n);
            case 'X' -> { int x = Math.min(cx, cols - 1); screen[cy].clear(x, Math.min(cols, x + n), bg); }
            case 'S' -> scrollUpNoHistory(n);
            case 'T' -> scrollDown(n);
            case 'm' -> sgr(p);
            case 'r' -> {
                int t = (a > 0 ? a : 1) - 1, b = (p.length > 1 && p[1] > 0 ? p[1] : rows) - 1;
                if (t < b && b < rows) { top = t; bottom = b; moveTo(0, 0); }
            }
            case 's' -> saveCursor();
            case 'u' -> restoreCursor();
            case 'h', 'l' -> { if (a == 4) insertMode = f == 'h'; }
            case 'n' -> {
                if (a == 6) reply.accept("\u001b[" + (cy + 1) + ";" + (Math.min(cx, cols - 1) + 1) + "R");
                else if (a == 5) reply.accept("\u001b[0n");
            }
            case 'c' -> reply.accept("\u001b[?1;2c");
            case 'g' -> { if (a == 3) Arrays.fill(tabs, false); else if (cx < cols) tabs[cx] = false; }
            default -> {}
        }
    }

    private void scrollUpNoHistory(int n) {
        for (int k = 0; k < n; k++) {
            System.arraycopy(screen, top + 1, screen, top, bottom - top);
            screen[bottom] = new Row(cols, bg);
        }
    }

    private static int[] params(String s) {
        if (s.isEmpty()) return new int[0];
        String[] parts = s.split("[;:]", -1);
        int[] p = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try { p[i] = parts[i].isEmpty() ? 0 : Integer.parseInt(parts[i]); } catch (NumberFormatException e) { p[i] = 0; }
        }
        return p;
    }

    private void moveTo(int x, int y) {
        cx = Math.clamp(x, 0, cols - 1);
        cy = Math.clamp(y, 0, rows - 1);
        pendingWrap = false;
    }

    private void eraseDisplay(int mode) {
        int x = Math.min(cx, cols - 1);
        switch (mode) {
            case 0 -> { screen[cy].clear(x, cols, bg); for (int y = cy + 1; y < rows; y++) screen[y].clear(0, cols, bg); }
            case 1 -> { screen[cy].clear(0, x + 1, bg); for (int y = 0; y < cy; y++) screen[y].clear(0, cols, bg); }
            case 2 -> { for (Row r : screen) { r.clear(0, cols, bg); r.wrapped = false; } }
            case 3 -> { if (screen == main) scrollback.clear(); }
            default -> {}
        }
    }

    private void eraseLine(int mode) {
        int x = Math.min(cx, cols - 1);
        Row r = screen[cy];
        switch (mode) {
            case 0 -> r.clear(x, cols, bg);
            case 1 -> r.clear(0, x + 1, bg);
            case 2 -> r.clear(0, cols, bg);
            default -> {}
        }
        if (mode != 1) r.wrapped = false;
    }

    private void deleteChars(int n) {
        Row r = screen[cy];
        int x = Math.min(cx, cols - 1);
        n = Math.min(n, cols - x);
        System.arraycopy(r.ch, x + n, r.ch, x, cols - x - n);
        System.arraycopy(r.fg, x + n, r.fg, x, cols - x - n);
        System.arraycopy(r.bg, x + n, r.bg, x, cols - x - n);
        System.arraycopy(r.attr, x + n, r.attr, x, cols - x - n);
        r.clear(cols - n, cols, bg);
    }

    private void privateModes(int[] p, boolean on) {
        for (int m : p) {
            switch (m) {
                case 1 -> appCursorKeys = on;
                case 7 -> autowrap = on;
                case 25 -> cursorVisible = on;
                case 47, 1047, 1049 -> {
                    if (on && screen != alt) {
                        if (m == 1049) { saveCursor(); savedMain = saved; }
                        screen = alt;
                        for (Row r : alt) r.clear(0, cols, DEFAULT);
                    } else if (!on && screen == alt) {
                        screen = main;
                        if (m == 1049 && savedMain != null) { saved = savedMain; restoreCursor(); }
                    }
                    pendingWrap = false;
                }
                case 2004 -> bracketedPaste = on;
                default -> {} // mouse reporting, focus events and others are not supported
            }
        }
    }

    private void sgr(int[] p) {
        if (p.length == 0) { fg = bg = DEFAULT; attr = 0; return; }
        for (int i = 0; i < p.length; i++) {
            int c = p[i];
            switch (c) {
                case 0 -> { fg = bg = DEFAULT; attr = 0; }
                case 1 -> attr |= BOLD;
                case 2 -> attr |= DIM;
                case 3 -> attr |= ITALIC;
                case 4 -> attr |= UNDERLINE;
                case 7 -> attr |= INVERSE;
                case 8 -> attr |= HIDDEN;
                case 9 -> attr |= STRIKE;
                case 21, 22 -> attr &= ~(BOLD | DIM);
                case 23 -> attr &= ~ITALIC;
                case 24 -> attr &= ~UNDERLINE;
                case 27 -> attr &= ~INVERSE;
                case 28 -> attr &= ~HIDDEN;
                case 29 -> attr &= ~STRIKE;
                case 39 -> fg = DEFAULT;
                case 49 -> bg = DEFAULT;
                case 38, 48 -> {
                    int color = DEFAULT;
                    if (i + 2 < p.length && p[i + 1] == 5) { color = p[i + 2] & 0xff; i += 2; }
                    else if (i + 4 < p.length && p[i + 1] == 2) {
                        color = TRUE_COLOR | (p[i + 2] & 0xff) << 16 | (p[i + 3] & 0xff) << 8 | (p[i + 4] & 0xff);
                        i += 4;
                    } else i = p.length;
                    if (c == 38) fg = color; else bg = color;
                }
                default -> {
                    if (c >= 30 && c <= 37) fg = c - 30;
                    else if (c >= 40 && c <= 47) bg = c - 40;
                    else if (c >= 90 && c <= 97) fg = c - 90 + 8;
                    else if (c >= 100 && c <= 107) bg = c - 100 + 8;
                }
            }
        }
    }

    private void osc() {
        String s = seq.toString();
        int semi = s.indexOf(';');
        if (semi > 0 && (s.startsWith("0;") || s.startsWith("2;"))) title = s.substring(semi + 1);
    }

    /** All rows on screen as text (for tests and debugging). */
    public List<String> lines() {
        List<String> l = new ArrayList<>();
        for (Row r : screen) l.add(r.text());
        return l;
    }
}
