package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Skui;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Rect;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Cancellable;
import dev.skui.platform.CursorShape;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Font;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Editing engine shared by {@link TextField}, {@link PasswordField} and {@link TextArea}: caret and selection,
 * keyboard navigation (by character, word, line, document), mouse selection (drag, double-click word,
 * triple-click line), clipboard, undo/redo with typing coalescing, a blinking caret and a context menu.
 */
public abstract class TextInput extends Component {
    private static final long BLINK_MS = 530, MERGE_MS = 1000;

    protected final StringBuilder text = new StringBuilder();
    protected int caret, anchor;
    private boolean editable = true;
    private final boolean multiline;
    private String placeholder = "";
    private int maxLength = Integer.MAX_VALUE;
    protected float scrollX;
    private float preferredCaretX = -1;
    private boolean caretOn = true;
    private Cancellable blink;
    private boolean dragging;
    private int dragUnit; // 1 char, 2 word, 3 line

    private record Snapshot(String text, int caret, int anchor) {}
    private final Deque<Snapshot> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private long lastTypeTime;
    private boolean lastWasTyping;

    private boolean wrap, submitOnEnter;
    private int textVersion;
    private int[] cachedStarts;
    private int cachedVersion = -1;
    private float cachedWrapW = -1;
    private final List<Consumer<String>> changeListeners = new ArrayList<>();
    private final List<Runnable> actionListeners = new ArrayList<>();
    private final Map<String, float[]> advanceCache = new HashMap<>();
    private Font cachedFont;

    protected TextInput(boolean multiline) {
        this.multiline = multiline;
        setFocusable(true);
        setCursor(CursorShape.TEXT);
    }

    // ---- public API -------------------------------------------------------------------------------

    public String getText() { return text.toString(); }

    public void setText(String s) {
        s = sanitize(s == null ? "" : s);
        if (s.contentEquals(text)) return;
        text.setLength(0);
        text.append(s);
        caret = anchor = Math.min(caret, text.length());
        undo.clear();
        redo.clear();
        lastWasTyping = false;
        changed();
    }

    public boolean isEditable() { return editable; }
    public void setEditable(boolean e) { editable = e; repaint(); }

    public String getPlaceholder() { return placeholder; }
    public void setPlaceholder(String p) { placeholder = p == null ? "" : p; repaint(); }

    public void setMaxLength(int n) { maxLength = n; }

    public void onChange(Consumer<String> l) { changeListeners.add(l); }

    /** Enter in a single-line field. */
    public void onAction(Runnable r) { actionListeners.add(r); }

    /** Runs the {@link #onAction} listeners, as if Enter was pressed (e.g. from a Send button). */
    public void fireAction() { for (Runnable r : List.copyOf(actionListeners)) r.run(); }

    public int getCaretPosition() { return caret; }

    public void setCaretPosition(int p) { moveCaret(clamp(p), false); }

    public int getSelectionStart() { return Math.min(caret, anchor); }
    public int getSelectionEnd() { return Math.max(caret, anchor); }
    public boolean hasSelection() { return caret != anchor; }
    public String getSelectedText() { return text.substring(getSelectionStart(), getSelectionEnd()); }

    public void select(int start, int end) {
        anchor = clamp(start);
        caret = clamp(end);
        caretMoved();
    }

    public void selectAll() { select(0, text.length()); }

    /** Replaces the selection (or inserts at the caret). */
    public void replaceSelection(String s) {
        if (!editable) return;
        s = sanitize(s);
        int a = getSelectionStart(), b = getSelectionEnd();
        int room = maxLength - (text.length() - (b - a));
        if (room <= 0 && !s.isEmpty() && b == a) return;
        if (s.length() > room) s = s.substring(0, Math.max(0, room));
        pushUndo(false);
        text.replace(a, b, s);
        caret = anchor = a + s.length();
        changed();
    }

    public void cut() { if (hasSelection() && canCopy()) { copy(); replaceSelection(""); } }
    public void copy() { if (hasSelection() && canCopy()) Skui.clipboard().setText(getSelectedText()); }
    public void paste() {
        String s = Skui.clipboard().getText();
        if (s != null) replaceSelection(s);
    }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }

    public void undo() {
        if (undo.isEmpty()) return;
        redo.push(snapshot());
        restore(undo.pop());
    }

    public void redo() {
        if (redo.isEmpty()) return;
        undo.push(snapshot());
        restore(redo.pop());
    }

    public boolean isMultiline() { return multiline; }

    /** Soft-wraps long lines at word boundaries to the component's width (multi-line inputs). */
    public void setLineWrap(boolean w) { wrap = w; textVersion++; revalidate(); repaint(); }

    public boolean isLineWrap() { return wrap; }

    /** Multi-line inputs: Enter fires {@link #onAction} and Shift+Enter inserts a newline (chat composers). */
    public void setSubmitOnEnter(boolean b) { submitOnEnter = b; }

    // ---- hooks ------------------------------------------------------------------------------------

    /** Text drawn for a raw line (password fields mask it). Must have the same length. */
    protected String display(String raw) { return raw; }

    protected boolean canCopy() { return true; }

    /** True to keep tab characters (code editors); otherwise each becomes four spaces. */
    protected boolean keepTabs() { return false; }

    /** Goes up with every change of the text, for caches of what is derived from it. */
    protected int textVersion() { return textVersion; }

    /** Draws a line's text at {@code x}; {@code xs} are its character boundaries. Code editors colour it. */
    protected void paintLine(Graphics g, String raw, int lineStart, float[] xs, float x, float baseline, int color) {
        g.color(color).drawString(display(raw), x, baseline);
    }

    /** Paints behind a line, under the selection: current-line and search highlights. */
    protected void paintLineBackground(Graphics g, int line, int lineStart, String raw, float[] xs, float x, float y, float lh) {}

    /** Call when {@link #display} output changes without a text change. */
    protected void displayChanged() {
        advanceCache.clear();
        revalidate();
        repaint();
    }

    /** Insertion filter, e.g. digits only. Return the accepted text. */
    protected String filter(String s) { return s; }

    /** Content area origin and height used for single-line vertical centring. */
    protected abstract float textLeft();

    protected abstract float textTop();

    protected float textRight() { return getWidth() - getPadding().right(); }

    // ---- internals --------------------------------------------------------------------------------

    private String sanitize(String s) {
        if (!multiline) s = s.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
        else s = s.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\t') sb.append(keepTabs() ? "\t" : "    ");
            else if (c >= 0x20 || c == '\n') sb.append(c);
        }
        return filter(sb.toString());
    }

    private int clamp(int p) { return Math.max(0, Math.min(text.length(), p)); }

    private Snapshot snapshot() { return new Snapshot(text.toString(), caret, anchor); }

    private void pushUndo(boolean typing) {
        long now = System.currentTimeMillis();
        boolean merge = typing && lastWasTyping && now - lastTypeTime < MERGE_MS && !hasSelection();
        if (!merge) {
            undo.push(snapshot());
            if (undo.size() > 200) undo.removeLast();
        }
        redo.clear();
        lastWasTyping = typing;
        lastTypeTime = now;
    }

    private void restore(Snapshot s) {
        text.setLength(0);
        text.append(s.text);
        caret = s.caret;
        anchor = s.anchor;
        lastWasTyping = false;
        changed();
    }

    private void changed() {
        textVersion++;
        advanceCache.clear();
        revalidate();
        caretMoved();
        String s = text.toString();
        for (Consumer<String> l : List.copyOf(changeListeners)) l.accept(s);
    }

    protected void caretMoved() {
        caretOn = true;
        restartBlink();
        ensureCaretVisible();
        repaint();
    }

    private void moveCaret(int pos, boolean extend) {
        caret = clamp(pos);
        if (!extend) anchor = caret;
        lastWasTyping = false;
        caretMoved();
    }

    // ---- line geometry ----------------------------------------------------------------------------

    protected float lineHeight() { return (float) Math.ceil(font().getSpacing()) + 1; }

    /** Width available for text when wrapping at the current size. */
    protected float wrapWidth() { return textRight() - textLeft() - 2; }

    /** Start offsets of each visual line (logical lines split further when soft-wrapping). */
    protected int[] lineStarts() { return lineStarts(wrap && getWidth() > 0 ? wrapWidth() : -1); }

    /** Visual line starts when wrapping to {@code wrapW} (≤ 0: no wrapping). */
    protected int[] lineStarts(float wrapW) {
        if (!multiline) return new int[]{0};
        if (cachedStarts != null && cachedVersion == textVersion && cachedWrapW == wrapW) return cachedStarts;
        List<Integer> starts = new ArrayList<>();
        int ls = 0, n = text.length();
        for (int i = 0; i <= n; i++) {
            if (i == n || text.charAt(i) == '\n') {
                starts.add(ls);
                if (wrapW > 0 && i > ls) addWraps(starts, ls, i, wrapW);
                ls = i + 1;
            }
        }
        cachedStarts = starts.stream().mapToInt(Integer::intValue).toArray();
        cachedVersion = textVersion;
        cachedWrapW = wrapW;
        return cachedStarts;
    }

    /** Greedy word wrap of the logical line [a, b); long words break anywhere. */
    private void addWraps(List<Integer> out, int a, int b, float maxW) {
        String line = text.substring(a, b);
        float[] xs = advances(line);
        int start = 0, lastBreak = -1;
        for (int k = 0; k < line.length(); k++) {
            if (xs[k + 1] - xs[start] > maxW && k > start) {
                int brk = lastBreak > start ? lastBreak : k;
                out.add(a + brk);
                start = brk;
                lastBreak = -1;
            }
            if (line.charAt(k) == ' ') lastBreak = k + 1;
        }
    }

    protected int lineOf(int pos, int[] starts) {
        int l = 0;
        while (l + 1 < starts.length && starts[l + 1] <= pos) l++;
        return l;
    }

    protected String lineText(int line, int[] starts) {
        int end = line + 1 < starts.length ? starts[line + 1] : text.length();
        if (line + 1 < starts.length && end > starts[line] && text.charAt(end - 1) == '\n') end--;
        return text.substring(starts[line], end);
    }

    /** x positions of every char boundary in a line (length + 1 entries), from glyph advances. */
    protected float[] advances(String raw) {
        Font f = font();
        if (f != cachedFont) { advanceCache.clear(); cachedFont = f; }
        return advanceCache.computeIfAbsent(raw, r -> {
            String s = display(r);
            float[] xs = new float[s.length() + 1];
            if (s.isEmpty()) return xs;
            short[] glyphs = f.getStringGlyphs(s);
            float[] w = f.getWidths(glyphs);
            int gi = 0;
            for (int i = 0; i < s.length(); i++) {
                float adv = 0;
                if (!Character.isLowSurrogate(s.charAt(i)) && gi < w.length) adv = w[gi++];
                if (s.charAt(i) == '\t') adv = f.measureTextWidth(" ") * 4; // ponytail: a fixed 4-space tab, not tab stops
                xs[i + 1] = xs[i] + adv;
            }
            return xs;
        });
    }

    /** Caret rectangle in local coordinates. */
    protected Rect caretRect(int pos) {
        int[] st = lineStarts();
        int line = lineOf(pos, st);
        float[] xs = advances(lineText(line, st));
        float x = textLeft() - scrollX + xs[pos - st[line]];
        return new Rect(x, textTop() + line * lineHeight(), 1, lineHeight());
    }

    protected int indexAt(float x, float y) {
        int[] st = lineStarts();
        int line = multiline ? (int) Math.floor((y - textTop()) / lineHeight()) : 0;
        line = Math.max(0, Math.min(st.length - 1, line));
        float[] xs = advances(lineText(line, st));
        float lx = x - textLeft() + scrollX;
        int best = 0;
        for (int i = 0; i < xs.length; i++) {
            if (Math.abs(xs[i] - lx) < Math.abs(xs[best] - lx)) best = i;
        }
        int p = st[line] + best;
        if (p > 0 && p < text.length() && Character.isLowSurrogate(text.charAt(p))) p--;
        return p;
    }

    private void ensureCaretVisible() {
        if (getWidth() <= 0) return;
        if (!multiline) {
            float[] xs = advances(text.toString());
            float cx = xs[caret];
            float avail = textRight() - textLeft();
            if (cx - scrollX > avail - 2) scrollX = cx - avail + 2;
            if (cx - scrollX < 0) scrollX = cx;
            scrollX = Math.max(0, Math.min(scrollX, Math.max(0, xs[xs.length - 1] - avail + 2)));
        } else {
            Rect r = caretRect(caret);
            scrollRectToVisible(new Rect(r.x() - 4, r.y() - 2, 8, r.height() + 4));
        }
    }

    // ---- word boundaries --------------------------------------------------------------------------

    private static boolean isWord(char c) { return Character.isLetterOrDigit(c) || c == '_'; }

    protected int wordLeft(int p) {
        while (p > 0 && !isWord(text.charAt(p - 1))) p--;
        while (p > 0 && isWord(text.charAt(p - 1))) p--;
        return p;
    }

    protected int wordRight(int p) {
        int n = text.length();
        while (p < n && !isWord(text.charAt(p))) p++;
        while (p < n && isWord(text.charAt(p))) p++;
        return p;
    }

    private int prevChar(int p) {
        if (p <= 0) return 0;
        p--;
        if (p > 0 && Character.isLowSurrogate(text.charAt(p)) && Character.isHighSurrogate(text.charAt(p - 1))) p--;
        return p;
    }

    private int nextChar(int p) {
        if (p >= text.length()) return text.length();
        p++;
        if (p < text.length() && Character.isLowSurrogate(text.charAt(p))) p++;
        return p;
    }

    // ---- input ------------------------------------------------------------------------------------

    @Override
    protected void onKey(KeyEvent e) {
        if (e.type() == KeyEvent.Type.TYPED) {
            String s = e.text();
            if (s != null && !s.isEmpty() && editable && s.chars().noneMatch(c -> c < 0x20 || c == 0x7f)) {
                String accepted = filter(s);
                if (!accepted.isEmpty()) {
                    int a = getSelectionStart(), b = getSelectionEnd();
                    if (text.length() - (b - a) + accepted.length() <= maxLength) {
                        pushUndo(true);
                        text.replace(a, b, accepted);
                        caret = anchor = a + accepted.length();
                        preferredCaretX = -1;
                        changed();
                    }
                }
                e.consume();
            }
            return;
        }
        if (!e.isPressed()) return;
        boolean shift = e.isShift(), word = e.isCtrl();
        int k = e.key();
        int[] st;
        switch (k) {
            case Keys.LEFT -> {
                if (hasSelection() && !shift) moveCaret(getSelectionStart(), false);
                else moveCaret(word ? wordLeft(caret) : prevChar(caret), shift);
                preferredCaretX = -1;
            }
            case Keys.RIGHT -> {
                if (hasSelection() && !shift) moveCaret(getSelectionEnd(), false);
                else moveCaret(word ? wordRight(caret) : nextChar(caret), shift);
                preferredCaretX = -1;
            }
            case Keys.HOME -> {
                st = lineStarts();
                moveCaret(word || !multiline ? 0 : st[lineOf(caret, st)], shift);
                preferredCaretX = -1;
            }
            case Keys.END -> {
                st = lineStarts();
                int l = lineOf(caret, st);
                moveCaret(word || !multiline ? text.length() : st[l] + lineText(l, st).length(), shift);
                preferredCaretX = -1;
            }
            case Keys.UP, Keys.DOWN, Keys.PAGE_UP, Keys.PAGE_DOWN -> {
                if (!multiline) return; // let spinners etc. handle it
                int lines = (k == Keys.PAGE_UP || k == Keys.PAGE_DOWN) ? Math.max(1, (int) (visibleRect().height() / lineHeight()) - 1) : 1;
                int dir = (k == Keys.UP || k == Keys.PAGE_UP) ? -1 : 1;
                Rect r = caretRect(caret);
                if (preferredCaretX < 0) preferredCaretX = r.x();
                float targetY = r.y() + r.height() / 2 + dir * lines * lineHeight();
                int p = targetY < textTop() ? 0 : indexAt(preferredCaretX, targetY);
                if (dir > 0 && targetY > textTop() + lineStarts().length * lineHeight()) p = text.length();
                float keep = preferredCaretX;
                moveCaret(p, shift);
                preferredCaretX = keep;
            }
            case Keys.BACKSPACE -> {
                if (!editable) return;
                if (!hasSelection()) anchor = word ? wordLeft(caret) : prevChar(caret);
                replaceSelection("");
            }
            case Keys.DELETE -> {
                if (!editable) return;
                if (shift && !word) { cut(); break; }
                if (!hasSelection()) anchor = word ? wordRight(caret) : nextChar(caret);
                replaceSelection("");
            }
            case Keys.ENTER -> {
                if (multiline && submitOnEnter && !shift && !actionListeners.isEmpty()) for (Runnable r : List.copyOf(actionListeners)) r.run();
                else if (multiline && editable && !e.isCtrl()) replaceSelection("\n");
                else if (!multiline && !actionListeners.isEmpty()) for (Runnable r : List.copyOf(actionListeners)) r.run();
                else return; // let the dialog's default button see it
            }
            case Keys.INSERT -> {
                if (shift) paste(); else if (word) copy(); else return;
            }
            default -> {
                if (!e.isCtrl() || e.isAlt()) return;
                switch (k) {
                    case 'a' -> selectAll();
                    case 'c' -> copy();
                    case 'x' -> cut();
                    case 'v' -> paste();
                    case 'z' -> { if (shift) redo(); else undo(); }
                    case 'y' -> redo();
                    default -> { return; }
                }
            }
        }
        e.consume();
    }

    @Override
    protected void onMouse(MouseEvent e) {
        switch (e.type()) {
            case PRESSED -> {
                if (e.isRight()) {
                    if (!hasSelection() || !(indexAt(e.x(), e.y()) >= getSelectionStart() && indexAt(e.x(), e.y()) <= getSelectionEnd()))
                        moveCaret(indexAt(e.x(), e.y()), false);
                    showContextMenu(e.x(), e.y());
                    return;
                }
                if (!e.isLeft()) return;
                int p = indexAt(e.x(), e.y());
                dragUnit = Math.min(3, Math.max(1, ((e.clickCount() - 1) % 3) + 1));
                preferredCaretX = -1;
                if (dragUnit == 1) moveCaret(p, e.isShift());
                else selectUnit(p, p);
                dragging = true;
            }
            case DRAGGED -> {
                if (!dragging) return;
                int p = indexAt(e.x(), e.y());
                if (dragUnit == 1) moveCaret(p, true);
                else selectUnit(anchor <= caret ? anchor : caret, p);
            }
            case RELEASED -> dragging = false;
            default -> {}
        }
    }

    private void selectUnit(int from, int to) {
        int a = Math.min(from, to), b = Math.max(from, to);
        if (dragUnit == 2) {
            int s = a, en = b;
            if (s < text.length() && isWord(text.charAt(s))) { while (s > 0 && isWord(text.charAt(s - 1))) s--; }
            if (en < text.length() && isWord(text.charAt(en))) { while (en < text.length() && isWord(text.charAt(en))) en++; }
            else if (en == s && en < text.length()) en++;
            anchor = s;
            caret = en;
        } else {
            int[] st = lineStarts();
            int la = lineOf(a, st), lb = lineOf(b, st);
            anchor = st[la];
            caret = lb + 1 < st.length ? st[lb + 1] : text.length();
        }
        caretMoved();
    }

    private void showContextMenu(float x, float y) {
        PopupMenu m = new PopupMenu();
        m.add(new MenuItem("Undo", this::undo).accelerator("Ctrl+Z")).setEnabled(editable && canUndo());
        m.add(new MenuItem("Redo", this::redo).accelerator("Ctrl+Shift+Z")).setEnabled(editable && canRedo());
        m.addSeparator();
        m.add(new MenuItem("Cut", this::cut).accelerator("Ctrl+X")).setEnabled(editable && hasSelection() && canCopy());
        m.add(new MenuItem("Copy", this::copy).accelerator("Ctrl+C")).setEnabled(hasSelection() && canCopy());
        m.add(new MenuItem("Paste", this::paste).accelerator("Ctrl+V")).setEnabled(editable);
        m.add(new MenuItem("Delete", () -> replaceSelection(""))).setEnabled(editable && hasSelection());
        m.addSeparator();
        m.add(new MenuItem("Select All", this::selectAll).accelerator("Ctrl+A")).setEnabled(text.length() > 0);
        m.show(this, x, y);
    }

    @Override
    protected void onFocusChanged(boolean focused) {
        if (focused) {
            if (!multiline && !dragging && getRootPane() != null && getRootPane().isFocusVisible()) selectAll();
            restartBlink();
        } else {
            stopBlink();
            dragging = false;
        }
        repaint();
    }

    @Override
    protected void removeNotify() { stopBlink(); }

    @Override
    protected void onResized() { ensureCaretVisible(); }

    private void restartBlink() {
        stopBlink();
        caretOn = true;
        if (isFocusOwner()) blink = Skui.every(BLINK_MS, () -> { caretOn = !caretOn; repaint(); });
    }

    private void stopBlink() {
        if (blink != null) { blink.cancel(); blink = null; }
    }

    // ---- painting ---------------------------------------------------------------------------------

    /** Paints placeholder or text lines with the selection and caret. Clip to the text area first. */
    protected void paintText(Graphics g) {
        Theme t = theme();
        Font f = font();
        g.font(f);
        float lh = lineHeight();
        boolean focused = isFocusOwner();
        if (text.isEmpty() && !placeholder.isEmpty()) {
            g.color(t.disabledText()).drawString(placeholder, textLeft(), g.centeredBaseline(textTop(), lh));
        }
        int[] st = lineStarts();
        int s0 = getSelectionStart(), s1 = getSelectionEnd();
        Rect vis = visibleRect();
        int first = multiline ? Math.max(0, (int) ((vis.y() - textTop()) / lh)) : 0;
        int last = multiline ? Math.min(st.length - 1, (int) ((vis.bottom() - textTop()) / lh) + 1) : 0;
        int fg = isEnabledInHierarchy() ? t.text() : t.disabledText();
        for (int l = first; l <= last; l++) {
            String raw = lineText(l, st);
            float y = textTop() + l * lh;
            float[] xs = advances(raw);
            int ls = st[l], le = ls + raw.length();
            paintLineBackground(g, l, ls, raw, xs, textLeft() - scrollX, y, lh);
            if (s1 > s0 && s0 <= le && s1 >= ls) {
                int a = Math.max(s0, ls) - ls, b = Math.min(s1, le) - ls;
                float x0 = textLeft() - scrollX + xs[a];
                float x1 = textLeft() - scrollX + xs[b] + (s1 > le && multiline ? 6 : 0);
                g.color(focused ? t.textSelection() : t.selectionInactive()).fillRect(x0, y, x1 - x0, lh);
            }
            if (!raw.isEmpty()) paintLine(g, raw, ls, xs, textLeft() - scrollX, g.centeredBaseline(y, lh), fg);
        }
        if (focused && caretOn && editable) {
            Rect r = caretRect(caret);
            g.color(t.text()).fillRect(Math.round(r.x()), r.y() + 2, 1.25f, r.height() - 4);
        }
    }
}
