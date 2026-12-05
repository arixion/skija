package dev.skui.widgets.code;

import dev.skui.core.event.KeyEvent;
import dev.skui.core.geom.Rect;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Keys;
import dev.skui.render.Fonts;
import dev.skui.render.Graphics;
import dev.skui.widgets.ScrollPane;
import dev.skui.widgets.TextArea;

import java.util.List;

/**
 * A code editor: monospaced text with line numbers, the current line marked, syntax colours ({@link Syntax}),
 * indentation keys (Tab, Shift+Tab, Enter keeps the indent) and search ({@link #find}, {@link #replace}).
 * Undo, clipboard and selection come from {@link TextArea}. Put it in {@link #scrollable()}.
 */
public class CodeEditor extends TextArea {
    private static final float GUTTER_PAD = 12;

    private String language;
    private List<Syntax.Token> tokens = List.of();
    private int tokensVersion = -1;
    private String query = "";
    private boolean matchCase;

    public CodeEditor() {
        setFont(Fonts.mono(13.5f));
        setLineWrap(false);
    }

    /** The language for syntax colours ("java", "md"…), or null for plain text. */
    public CodeEditor language(String lang) { language = lang; tokensVersion = -1; repaint(); return this; }

    public String language() { return language; }

    @Override
    public ScrollPane scrollable() { return new ScrollPane(this).trackWidth(false).bordered(false); }

    @Override
    protected boolean keepTabs() { return true; }

    // ---- search -----------------------------------------------------------------------------------

    /** Marks every match of {@code q} (empty: none) and remembers it for {@link #find} and {@link #replace}. */
    public void search(String q, boolean matchCase) {
        query = q == null ? "" : q;
        this.matchCase = matchCase;
        repaint();
    }

    /** Number of matches of the current search. */
    public int matchCount() {
        int n = 0;
        for (int i = indexOf(0); i >= 0; i = indexOf(i + query.length())) n++;
        return n;
    }

    /** Selects the next (or previous) match after the selection, wrapping around. False when nothing matches. */
    public boolean find(boolean forward) {
        if (query.isEmpty()) return false;
        int at;
        if (forward) {
            at = indexOf(getSelectionEnd());
            if (at < 0) at = indexOf(0);
        } else {
            at = lastIndexOf(getSelectionStart() - 1);
            if (at < 0) at = lastIndexOf(getText().length());
        }
        if (at < 0) return false;
        select(at, at + query.length());
        return true;
    }

    /** Replaces the selected match with {@code with} and selects the next one. */
    public boolean replace(String with) {
        if (query.isEmpty()) return false;
        if (hasSelection() && isMatch(getSelectionStart()) && getSelectionEnd() - getSelectionStart() == query.length()) replaceSelection(with);
        return find(true);
    }

    /** Replaces every match, as one undo step. Returns how many. */
    public int replaceAll(String with) {
        if (query.isEmpty()) return 0;
        String s = getText();
        StringBuilder out = new StringBuilder();
        int from = 0, n = 0;
        for (int i = indexOf(0); i >= 0; i = indexOf(i + query.length())) {
            out.append(s, from, i).append(with);
            from = i + query.length();
            n++;
        }
        if (n == 0) return 0;
        out.append(s, from, s.length());
        int caret = Math.min(getCaretPosition(), out.length());
        selectAll();
        replaceSelection(out.toString());
        setCaretPosition(caret);
        return n;
    }

    private boolean isMatch(int i) { return getText().regionMatches(!matchCase, i, query, 0, query.length()); }

    private int indexOf(int from) {
        if (query.isEmpty()) return -1;
        String s = getText();
        for (int i = Math.max(0, from); i + query.length() <= s.length(); i++) if (s.regionMatches(!matchCase, i, query, 0, query.length())) return i;
        return -1;
    }

    private int lastIndexOf(int from) {
        if (query.isEmpty()) return -1;
        String s = getText();
        for (int i = Math.min(from, s.length() - query.length()); i >= 0; i--) if (s.regionMatches(!matchCase, i, query, 0, query.length())) return i;
        return -1;
    }

    // ---- keys -------------------------------------------------------------------------------------

    /** The indent unit: a tab if the file indents with tabs, else four spaces. */
    private String indentUnit() { return getText().contains("\n\t") || getText().startsWith("\t") ? "\t" : "    "; }

    @Override
    protected void onKey(KeyEvent e) {
        if (e.isPressed() && isEditable() && !e.isCtrl() && !e.isAlt()) {
            if (e.key() == Keys.TAB) {
                if (e.isShift() || hasSelection() && getSelectedText().contains("\n")) indentLines(!e.isShift());
                else replaceSelection(indentUnit());
                e.consume();
                return;
            }
            if (e.key() == Keys.ENTER && !e.isShift()) {
                String s = getText();
                int ls = s.lastIndexOf('\n', getSelectionStart() - 1) + 1, k = ls;
                while (k < getSelectionStart() && (s.charAt(k) == ' ' || s.charAt(k) == '\t')) k++;
                replaceSelection("\n" + s.substring(ls, k));
                e.consume();
                return;
            }
        }
        super.onKey(e);
    }

    /** Indents (or outdents) every line the selection touches, keeping those lines selected. */
    private void indentLines(boolean in) {
        String s = getText(), unit = indentUnit();
        int a = s.lastIndexOf('\n', getSelectionStart() - 1) + 1;
        int b = getSelectionEnd();
        if (b > a && b > getSelectionStart() && s.charAt(b - 1) == '\n') b--;
        int end = s.indexOf('\n', b);
        if (end < 0) end = s.length();
        StringBuilder out = new StringBuilder();
        for (String line : s.substring(a, end).split("\n", -1)) {
            if (out.length() > 0) out.append('\n');
            if (in) out.append(line.isEmpty() ? "" : unit).append(line);
            else {
                int cut = line.startsWith("\t") ? 1 : 0;
                if (cut == 0) while (cut < 4 && cut < line.length() && line.charAt(cut) == ' ') cut++;
                out.append(line.substring(cut));
            }
        }
        select(a, end);
        replaceSelection(out.toString());
        select(a, a + out.length());
    }

    // ---- painting ---------------------------------------------------------------------------------

    private float gutterWidth() {
        int lines = 1;
        String s = getText();
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '\n') lines++;
        int digits = Math.max(3, String.valueOf(lines).length());
        return digits * font().measureTextWidth("0") + 2 * GUTTER_PAD;
    }

    @Override
    protected float textLeft() { return gutterWidth() + 4; }

    @Override
    protected void paintLineBackground(Graphics g, int line, int lineStart, String raw, float[] xs, float x, float y, float lh) {
        Theme t = theme();
        int caret = getCaretPosition();
        if (!hasSelection() && caret >= lineStart && caret <= lineStart + raw.length()) {
            g.color(t.hoverRow()).fillRect(visibleRect().x(), y, visibleRect().width(), lh);
        }
        if (query.isEmpty()) return;
        String s = getText();
        for (int i = indexOf(lineStart); i >= 0 && i < lineStart + raw.length(); i = indexOf(i + query.length())) {
            int a = i - lineStart, b = Math.min(raw.length(), a + query.length());
            g.color(t.selectionInactive()).fillRect(x + xs[a], y, xs[b] - xs[a], lh);
            if (i + query.length() > s.length()) break;
        }
    }

    @Override
    protected void paintLine(Graphics g, String raw, int lineStart, float[] xs, float x, float baseline, int color) {
        if (tokensVersion != textVersion()) {
            tokens = Syntax.highlight(getText(), language); // ponytail: re-lexes the whole file per edit; fine up to a few MB
            tokensVersion = textVersion();
        }
        int end = lineStart + raw.length(), at = lineStart;
        int k = firstToken(lineStart);
        for (; k < tokens.size() && tokens.get(k).start() < end; k++) {
            Syntax.Token tk = tokens.get(k);
            int a = Math.max(tk.start(), lineStart), b = Math.min(tk.end(), end);
            if (b <= a) continue;
            if (a > at) run(g, raw, at - lineStart, a - lineStart, xs, x, baseline, color);
            run(g, raw, a - lineStart, b - lineStart, xs, x, baseline, Syntax.color(tk.kind(), theme()));
            at = b;
        }
        if (at < end) run(g, raw, at - lineStart, end - lineStart, xs, x, baseline, color);
    }

    /** The first token that may reach {@code pos} (tokens are in order and don't overlap). */
    private int firstToken(int pos) {
        int lo = 0, hi = tokens.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (tokens.get(mid).end() <= pos) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    /** Draws raw[a, b) at its own x positions, skipping tabs (their width is in {@code xs}). */
    private static void run(Graphics g, String raw, int a, int b, float[] xs, float x, float baseline, int color) {
        g.color(color);
        int i = a;
        while (i < b) {
            int tab = raw.indexOf('\t', i);
            int j = tab < 0 || tab >= b ? b : tab;
            if (j > i) g.drawString(raw.substring(i, j), x + xs[i], baseline);
            i = j + 1;
        }
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        Rect vis = visibleRect();
        g.color(t.inputBackground()).fillRect(vis.x(), vis.y(), vis.width(), vis.height());
        paintText(g);
        // the gutter stays put while the text scrolls sideways under it
        float gw = gutterWidth(), lh = lineHeight();
        g.color(t.inputBackground()).fillRect(vis.x(), vis.y(), gw, vis.height());
        g.font(font());
        String s = getText();
        int caretLine = 0;
        for (int i = 0; i < getCaretPosition(); i++) if (s.charAt(i) == '\n') caretLine++;
        int lines = 1;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '\n') lines++;
        int first = Math.max(0, (int) ((vis.y() - textTop()) / lh)), last = Math.min(lines - 1, (int) ((vis.bottom() - textTop()) / lh) + 1);
        for (int l = first; l <= last; l++) {
            String n = String.valueOf(l + 1);
            float y = textTop() + l * lh;
            g.color(l == caretLine ? t.text() : t.disabledText())
                    .drawString(n, vis.x() + gw - GUTTER_PAD - font().measureTextWidth(n), g.centeredBaseline(y, lh));
        }
    }
}
