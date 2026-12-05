package dev.skui.terminal;

import dev.skui.core.Component;
import dev.skui.core.Skui;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.event.ScrollEvent;
import dev.skui.core.theme.Theme;
import dev.skui.platform.CursorShape;
import dev.skui.platform.Keys;
import dev.skui.render.Fonts;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontMetrics;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * A terminal: runs a program (by default the user's shell) in a {@link Pty} and shows its {@link TerminalScreen}.
 * Keys go to the program; drag to select, Ctrl+Shift+C (or Ctrl+C with a selection) copies, Ctrl+Shift+V or
 * Shift+Insert pastes, and the wheel scrolls back through earlier output.
 */
public class TerminalView extends Component {
    private static final float PAD = 6;
    /** Windows Terminal's "Campbell" scheme for the 16 ANSI colours. */
    private static final int[] ANSI = {
            0xFF0C0C0C, 0xFFC50F1F, 0xFF13A10E, 0xFFC19C00, 0xFF0037DA, 0xFF881798, 0xFF3A96DD, 0xFFCCCCCC,
            0xFF767676, 0xFFE74856, 0xFF16C60C, 0xFFF9F1A5, 0xFF3B78FF, 0xFFB4009E, 0xFF61D6D6, 0xFFF2F2F2};

    private final float fontSize;
    private final TerminalScreen screen;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "terminal-input");
        t.setDaemon(true);
        return t;
    });
    private Pty pty;
    private IntSupplier background, foreground;
    private IntConsumer onExit = code -> {};
    private boolean repaintQueued;
    /** Lines scrolled back from the live screen. */
    private int scrollBack;
    /** Selection ends as (absolute line, column); absolute lines count from the first line ever shown. */
    private long selLine0 = -1, selLine1;
    private int selCol0, selCol1;
    private boolean selecting;

    public TerminalView() { this(13); }

    public TerminalView(float fontSize) {
        this.fontSize = fontSize;
        screen = new TerminalScreen(80, 24, this::send);
        setFocusable(true);
        setCursor(CursorShape.TEXT);
    }

    /** Background and default text colours; by default the theme's window background and text. */
    public TerminalView colors(IntSupplier background, IntSupplier foreground) {
        this.background = background;
        this.foreground = foreground;
        repaint();
        return this;
    }

    /** Called (on the UI thread) with the exit code when the program ends. */
    public TerminalView onExit(IntConsumer c) { onExit = c; return this; }

    /** Starts the user's shell in {@code dir}. */
    public void start(Path dir) throws IOException { start(Pty.defaultShell(), dir); }

    /** Starts {@code command} in {@code dir}, ending any program running here first. */
    public void start(List<String> command, Path dir) throws IOException {
        close();
        Pty p = Pty.start(command, dir, Map.of("TERM", "xterm-256color", "COLORTERM", "truecolor"), screen.cols(), screen.rows());
        pty = p;
        Thread reader = new Thread(() -> pump(p), "terminal-output");
        reader.setDaemon(true);
        reader.start();
    }

    /** True while a program is running here. */
    public boolean isRunning() { return pty != null && pty.isAlive(); }

    /** The screen (lock on it while reading). */
    public TerminalScreen screen() { return screen; }

    /** Types text into the program, as if from the keyboard. */
    public void send(String text) {
        Pty p = pty;
        if (p == null || text.isEmpty()) return;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        writer.execute(() -> {
            try { p.input().write(bytes); p.input().flush(); } catch (IOException ignored) {} // the program has gone
        });
    }

    /** Ends the program, if any. */
    public void close() {
        Pty p = pty;
        pty = null;
        if (p != null) p.close();
    }

    private void pump(Pty p) {
        try (Reader in = new InputStreamReader(p.output(), StandardCharsets.UTF_8)) {
            char[] buf = new char[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                String s = new String(buf, 0, n);
                synchronized (screen) { screen.feed(s); }
                queueRepaint();
            }
        } catch (IOException ignored) {
            // the terminal closed
        }
        int code;
        try { code = p.waitFor(); } catch (InterruptedException e) { code = -1; }
        int exit = code;
        Skui.invokeLater(() -> { if (pty == p || pty == null) onExit.accept(exit); });
    }

    private void queueRepaint() {
        synchronized (this) {
            if (repaintQueued) return;
            repaintQueued = true;
        }
        Skui.invokeLater(() -> {
            synchronized (this) { repaintQueued = false; }
            repaint();
        });
    }

    // ---- geometry --------------------------------------------------------------------------------

    private Font monoFont() { return Fonts.mono(fontSize); }

    private float cellWidth() { return monoFont().measureTextWidth("M"); }

    private float lineHeight() {
        FontMetrics m = monoFont().getMetrics();
        return (float) Math.ceil((m.getDescent() - m.getAscent()) * 1.2f);
    }

    @Override
    protected void onResized() {
        int cols = Math.max(2, (int) ((getWidth() - 2 * PAD) / cellWidth()));
        int rows = Math.max(1, (int) ((getHeight() - 2 * PAD) / lineHeight()));
        synchronized (screen) {
            if (cols == screen.cols() && rows == screen.rows()) return;
            screen.resize(cols, rows);
        }
        Pty p = pty;
        if (p != null) p.resize(cols, rows);
    }

    // ---- painting --------------------------------------------------------------------------------

    private int color(int c, int fallback) {
        if (c == TerminalScreen.DEFAULT) return fallback;
        if ((c & TerminalScreen.TRUE_COLOR) != 0) return 0xFF000000 | (c & 0xFFFFFF);
        if (c < 16) return ANSI[c];
        if (c < 232) {
            int i = c - 16, r = i / 36, g = i / 6 % 6, b = i % 6;
            return 0xFF000000 | level(r) << 16 | level(g) << 8 | level(b);
        }
        int v = 8 + (c - 232) * 10;
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    private static int level(int i) { return i == 0 ? 0 : 55 + i * 40; }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        int bg0 = background != null ? background.getAsInt() : t.windowBackground();
        int fg0 = foreground != null ? foreground.getAsInt() : t.text();
        g.color(bg0).fillRect(0, 0, getWidth(), getHeight());
        Font regular = monoFont();
        float cw = cellWidth(), lh = lineHeight();
        FontMetrics m = regular.getMetrics();
        float baseline = (lh - (m.getDescent() - m.getAscent())) / 2 - m.getAscent();
        synchronized (screen) {
            int rows = screen.rows();
            long firstAbs = screen.scrolledOff() - scrollBack;
            for (int r = 0; r < rows; r++) {
                TerminalScreen.Row row = screen.row(r - scrollBack);
                if (row == null) continue;
                float y = PAD + r * lh;
                long abs = firstAbs + r;
                for (int x = 0; x < row.length(); x++) {
                    int a = row.attr(x);
                    int fg = color(row.fg(x), fg0), bg = row.bg(x) == TerminalScreen.DEFAULT ? bg0 : color(row.bg(x), bg0);
                    if ((a & TerminalScreen.BOLD) != 0 && row.fg(x) >= 0 && row.fg(x) < 8) fg = ANSI[row.fg(x) + 8]; // bold brightens
                    if ((a & TerminalScreen.INVERSE) != 0) { int s = fg; fg = bg; bg = s; }
                    boolean selected = isSelected(abs, x);
                    if (selected) bg = t.textSelection();
                    if (bg != bg0 || selected) g.color(bg).fillRect(PAD + x * cw, y, cw, lh);
                    int ch = row.ch(x);
                    if (ch == ' ' || (a & TerminalScreen.HIDDEN) != 0) continue;
                    if ((a & TerminalScreen.DIM) != 0) fg = (fg & 0xFFFFFF) | 0x99000000;
                    g.font(regular).color(fg).drawString(Character.toString(ch), PAD + x * cw, y + baseline);
                    if ((a & TerminalScreen.BOLD) != 0) g.drawString(Character.toString(ch), PAD + x * cw + 0.6f, y + baseline); // ponytail: overstrike bold; a bold mono face if it looks thin
                    if ((a & TerminalScreen.UNDERLINE) != 0) g.fillRect(PAD + x * cw, y + baseline + 2, cw, 1);
                    if ((a & TerminalScreen.STRIKE) != 0) g.fillRect(PAD + x * cw, y + lh / 2, cw, 1);
                }
            }
            if (scrollBack == 0 && screen.cursorVisible() && pty != null) {
                float x = PAD + screen.cursorX() * cw, y = PAD + screen.cursorY() * lh;
                g.color(fg0);
                if (isFocusOwner()) {
                    g.fillRect(x, y, cw, lh);
                    int ch = screen.row(screen.cursorY()).ch(screen.cursorX());
                    if (ch != ' ') g.font(regular).color(bg0).drawString(Character.toString(ch), x, y + baseline);
                } else {
                    g.strokeWidth(1).drawRect(x + 0.5f, y + 0.5f, cw - 1, lh - 1);
                }
            }
        }
    }

    private boolean isSelected(long line, int col) {
        if (selLine0 < 0) return false;
        long l0 = selLine0, l1 = selLine1;
        int c0 = selCol0, c1 = selCol1;
        if (l1 < l0 || l1 == l0 && c1 < c0) { l0 = selLine1; l1 = selLine0; c0 = selCol1; c1 = selCol0; }
        if (line < l0 || line > l1) return false;
        if (line == l0 && col < c0) return false;
        return line != l1 || col < c1;
    }

    // ---- mouse -----------------------------------------------------------------------------------

    private long lineAt(float y) {
        int r = Math.clamp((int) ((y - PAD) / lineHeight()), 0, screen.rows() - 1);
        return screen.scrolledOff() - scrollBack + r;
    }

    private int colAt(float x) { return Math.clamp(Math.round((x - PAD) / cellWidth()), 0, screen.cols()); }

    @Override
    protected void onMouse(MouseEvent e) {
        switch (e.type()) {
            case PRESSED -> {
                requestFocus();
                if (!e.isLeft()) return;
                synchronized (screen) { selLine0 = selLine1 = lineAt(e.y()); selCol0 = selCol1 = colAt(e.x()); }
                selecting = true;
                repaint();
            }
            case DRAGGED -> {
                if (!selecting) return;
                synchronized (screen) { selLine1 = lineAt(e.y()); selCol1 = colAt(e.x()); }
                repaint();
            }
            case RELEASED -> {
                selecting = false;
                if (selLine0 == selLine1 && selCol0 == selCol1) { selLine0 = -1; repaint(); }
            }
            default -> {}
        }
    }

    @Override
    protected void onScroll(ScrollEvent e) {
        int lines = Math.round(-e.dy() * 3);
        if (lines == 0) lines = e.dy() < 0 ? 1 : e.dy() > 0 ? -1 : 0;
        synchronized (screen) { scrollBack = Math.clamp(scrollBack + lines, 0, screen.scrollbackSize()); }
        repaint();
        e.consume();
    }

    /** The selected text, or "". */
    public String selectedText() {
        if (selLine0 < 0) return "";
        synchronized (screen) {
            long off = screen.scrolledOff();
            return screen.text((int) (selLine0 - off), selCol0, (int) (selLine1 - off), selCol1);
        }
    }

    // ---- keys ------------------------------------------------------------------------------------

    @Override
    protected void onKey(KeyEvent e) {
        if (e.type() == KeyEvent.Type.TYPED) {
            String s = e.text();
            if (s != null && !s.isEmpty() && !e.isCtrl() && !e.isAlt() && s.chars().noneMatch(c -> c < 0x20 || c == 0x7f)) {
                type(s);
                e.consume();
            }
            return;
        }
        if (e.type() != KeyEvent.Type.PRESSED) return;
        int k = Keys.normalize(e.key());
        if (e.isCtrl() && e.isShift() && k == 'c' || e.isCtrl() && !e.isShift() && k == 'c' && !selectedText().isEmpty()) {
            Skui.clipboard().setText(selectedText());
            selLine0 = -1;
            repaint();
            e.consume();
            return;
        }
        if (e.isCtrl() && e.isShift() && k == 'v' || e.isShift() && k == Keys.INSERT) {
            String clip = Skui.clipboard().getText();
            if (clip != null) paste(clip);
            e.consume();
            return;
        }
        String seq = sequence(k, e.isCtrl(), e.isAlt(), e.isShift());
        if (seq != null) {
            type(seq);
            e.consume();
        }
    }

    private void type(String s) {
        if (scrollBack != 0 || selLine0 >= 0) { scrollBack = 0; selLine0 = -1; repaint(); }
        send(s);
    }

    private void paste(String text) {
        String t = text.replace("\r\n", "\r").replace('\n', '\r');
        boolean bracketed;
        synchronized (screen) { bracketed = screen.bracketedPaste(); }
        type(bracketed ? "\u001b[200~" + t + "\u001b[201~" : t);
    }

    /** What a key sends, or null for keys that are left to the window (and plain text, which comes typed). */
    private String sequence(int k, boolean ctrl, boolean alt, boolean shift) {
        boolean app;
        synchronized (screen) { app = screen.appCursorKeys(); }
        String esc = "\u001b";
        String arrow = app ? esc + "O" : esc + "[";
        String s = switch (k) {
            case Keys.ENTER -> "\r";
            case Keys.BACKSPACE -> ctrl ? "\u0008" : "\u007f";
            case Keys.TAB -> shift ? esc + "[Z" : "\t";
            case Keys.ESCAPE -> esc;
            case Keys.UP -> arrow + "A";
            case Keys.DOWN -> arrow + "B";
            case Keys.RIGHT -> arrow + "C";
            case Keys.LEFT -> arrow + "D";
            case Keys.HOME -> arrow + "H";
            case Keys.END -> arrow + "F";
            case Keys.INSERT -> esc + "[2~";
            case Keys.DELETE -> esc + "[3~";
            case Keys.PAGE_UP -> esc + "[5~";
            case Keys.PAGE_DOWN -> esc + "[6~";
            case Keys.F1 -> esc + "OP";
            case Keys.F2 -> esc + "OQ";
            case Keys.F3 -> esc + "OR";
            case Keys.F4 -> esc + "OS";
            case Keys.F5 -> esc + "[15~";
            case Keys.F6 -> esc + "[17~";
            case Keys.F7 -> esc + "[18~";
            case Keys.F8 -> esc + "[19~";
            case Keys.F9 -> esc + "[20~";
            case Keys.F10 -> esc + "[21~";
            case Keys.F11 -> esc + "[23~";
            case Keys.F12 -> esc + "[24~";
            default -> null;
        };
        if (s != null) {
            // Ctrl/Alt/Shift on arrows and the like: xterm's modifier parameter (ESC [ 1 ; m X)
            int mod = 1 + (shift ? 1 : 0) + (alt ? 2 : 0) + (ctrl ? 4 : 0);
            if (mod > 1 && s.length() == 3 && (s.startsWith(esc + "[") || s.startsWith(esc + "O")) && k != Keys.TAB) {
                return esc + "[1;" + mod + s.charAt(2);
            }
            return alt && s.length() == 1 ? esc + s : s;
        }
        if (ctrl && !alt) {
            if (k >= 'a' && k <= 'z') return Character.toString((char) (k - 'a' + 1));
            return switch (k) {
                case ' ', '2', '@' -> "\u0000";
                case '[' -> esc;
                case '\\' -> "\u001c";
                case ']' -> "\u001d";
                case '6' -> "\u001e";
                case '/' -> "\u001f"; // not Ctrl+-: that zooms the window
                default -> null;
            };
        }
        if (alt && !ctrl && k >= 0x20 && k < 0x7f) return esc + (shift ? Character.toString(Character.toUpperCase((char) k)) : Character.toString((char) k));
        return null;
    }
}
