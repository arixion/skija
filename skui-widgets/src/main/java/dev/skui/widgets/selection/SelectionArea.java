package dev.skui.widgets.selection;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.Skui;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Rect;
import dev.skui.core.geom.Size;
import dev.skui.platform.Keys;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Makes the text of every {@link Selectable} inside it selectable as one run, like a web page: drag (from
 * anywhere in the area, across components), double-click for a word, triple-click for a paragraph, Shift+click to
 * extend. With the keyboard: Ctrl+C copies, Ctrl+A selects everything, Shift+arrows / Home / End extend, Escape
 * clears (and lets the key go on). Selected texts are joined with newlines. Presses on focusable components
 * (buttons, …) are left to them.
 */
public class SelectionArea extends Container {
    private final Component content;
    private Selectable anchor, focus;
    private int anchorOff, focusOff;
    /** For word / paragraph drags: the unit picked first, which always stays selected. */
    private int[] anchorRange;
    private int clickMode;
    private boolean dragging;
    private Set<Selectable> highlighted = new HashSet<>();

    public SelectionArea(Component content) {
        this.content = content;
        add(content);
        setFocusable(true);
        addMouseFilter(this::filter);
    }

    public Component getContent() { return content; }

    // ---- what is selected ---------------------------------------------------------------------------

    public boolean hasSelection() { return !getSelectedText().isEmpty(); }

    /** The selected text; units joined with newlines. */
    public String getSelectedText() {
        List<Selectable> units = units();
        int ia = units.indexOf(anchor), ib = units.indexOf(focus);
        if (ia < 0 || ib < 0) return "";
        boolean forward = ia < ib || ia == ib && anchorOff <= focusOff;
        int i0 = forward ? ia : ib, i1 = forward ? ib : ia;
        int o0 = forward ? anchorOff : focusOff, o1 = forward ? focusOff : anchorOff;
        StringBuilder b = new StringBuilder();
        for (int i = i0; i <= i1; i++) {
            String t = units.get(i).selectableText();
            int s = i == i0 ? Math.min(o0, t.length()) : 0, e = i == i1 ? Math.min(o1, t.length()) : t.length();
            if (i > i0) b.append('\n');
            if (s < e) b.append(t, s, e);
        }
        return b.toString();
    }

    public void selectAll() {
        List<Selectable> units = units();
        if (units.isEmpty()) return;
        anchor = units.getFirst();
        anchorOff = 0;
        focus = units.getLast();
        focusOff = focus.selectableText().length();
        apply();
    }

    public void clearSelection() {
        anchor = focus = null;
        apply();
    }

    /** Copies the selection to the clipboard; false if nothing is selected. */
    public boolean copy() {
        String t = getSelectedText();
        if (t.isEmpty()) return false;
        Skui.clipboard().setText(t);
        return true;
    }

    // ---- layout: the content fills the area ---------------------------------------------------------

    @Override
    public void doLayout() { content.setBounds(0, 0, getWidth(), getHeight()); }

    @Override
    protected float computeHeightForWidth(float w) { return content.heightForWidth(w); }

    @Override
    protected Size computePreferredSize() { return content.getPreferredSize(); }

    @Override
    protected void onFocusChanged(boolean focused) { apply(); }

    // ---- mouse --------------------------------------------------------------------------------------

    private void filter(Component target, MouseEvent e) {
        switch (e.type()) {
            case PRESSED -> {
                if (!e.isLeft() || interactive(target)) return;
                Pos p = locate(e.x(), e.y());
                if (p == null) { clearSelection(); return; }
                dragging = true;
                clickMode = Math.min(3, Math.max(1, e.clickCount()));
                if (e.isShift() && anchor != null && clickMode == 1) {
                    anchorRange = null;
                    focus = p.unit();
                    focusOff = p.offset();
                } else {
                    anchor = focus = p.unit();
                    anchorRange = clickMode == 1 ? null : clickMode == 2 ? p.unit().wordAt(p.offset()) : new int[]{0, p.unit().selectableText().length()};
                    anchorOff = anchorRange == null ? p.offset() : anchorRange[0];
                    focusOff = anchorRange == null ? p.offset() : anchorRange[1];
                }
                if (!isFocusOwner()) requestFocus();
                apply();
            }
            case DRAGGED -> {
                if (!dragging) return;
                Pos p = locate(e.x(), e.y());
                if (p == null) return;
                extendTo(p);
                scrollRectToVisible(new Rect(e.x() - 1, e.y() - 12, 2, 24));
                apply();
            }
            case RELEASED -> dragging = false;
            default -> {}
        }
    }

    /** Drag to {@code p}: by character, or by word / paragraph keeping the first one picked. */
    private void extendTo(Pos p) {
        if (anchorRange == null) { focus = p.unit(); focusOff = p.offset(); return; }
        int[] r = clickMode == 2 ? p.unit().wordAt(p.offset()) : new int[]{0, p.unit().selectableText().length()};
        List<Selectable> units = units();
        int ia = units.indexOf(anchor), ip = units.indexOf(p.unit());
        boolean before = ip < ia || ip == ia && r[0] < anchorRange[0];
        anchorOff = before ? anchorRange[1] : anchorRange[0];
        focus = p.unit();
        focusOff = before ? r[0] : r[1];
    }

    /** True if a press on {@code target} belongs to it (a button, a field…) rather than to the selection. */
    private boolean interactive(Component target) {
        for (Component c = target; c != null && c != this; c = c.getParent()) {
            if (c instanceof Selectable) return false;
            if (c.isFocusable()) return true;
        }
        return false;
    }

    private record Pos(Selectable unit, int offset) {}

    /** The selectable position nearest a point in the area: in the unit under it, else the next one below. */
    private Pos locate(float ax, float ay) {
        List<Selectable> units = units();
        if (units.isEmpty()) return null;
        float ox = rootX(), oy = rootY();
        Selectable best = null;
        float bestDx = Float.MAX_VALUE;
        for (Selectable u : units) {
            Component c = (Component) u;
            float x = c.rootX() - ox, y = c.rootY() - oy;
            if (ay >= y && ay < y + c.getHeight()) {
                float dx = ax < x ? x - ax : ax > x + c.getWidth() ? ax - x - c.getWidth() : 0;
                if (dx < bestDx) { bestDx = dx; best = u; }
            }
        }
        if (best != null) {
            Component c = (Component) best;
            return new Pos(best, best.offsetAt(ax - (c.rootX() - ox), ay - (c.rootY() - oy)));
        }
        for (Selectable u : units) {
            if (((Component) u).rootY() - oy > ay) return new Pos(u, 0); // in a gap: the start of what follows
        }
        Selectable last = units.getLast();
        return new Pos(last, last.selectableText().length());
    }

    /** The showing selectables, in reading (tree) order. */
    List<Selectable> units() {
        List<Selectable> out = new ArrayList<>();
        collect(content, out);
        return out;
    }

    private static void collect(Component c, List<Selectable> out) {
        if (!c.isVisible()) return;
        if (c instanceof Selectable s) out.add(s);
        if (c instanceof Container k) for (Component child : k.getComponents()) collect(child, out);
    }

    /** Shows the selection: highlights each unit it covers, clears the rest. */
    private void apply() {
        List<Selectable> units = units();
        int ia = units.indexOf(anchor), ib = units.indexOf(focus);
        if (ia < 0 || ib < 0) { anchor = focus = null; ia = ib = -1; } // a unit went away (e.g. text streamed in)
        Set<Selectable> now = new HashSet<>();
        if (ia >= 0) {
            boolean forward = ia < ib || ia == ib && anchorOff <= focusOff;
            int i0 = forward ? ia : ib, i1 = forward ? ib : ia;
            int o0 = forward ? anchorOff : focusOff, o1 = forward ? focusOff : anchorOff;
            boolean active = isFocusOwner();
            for (int i = i0; i <= i1; i++) {
                Selectable u = units.get(i);
                int len = u.selectableText().length();
                u.setSelectionHighlight(i == i0 ? Math.min(o0, len) : 0, i == i1 ? Math.min(o1, len) : len, active);
                now.add(u);
            }
        }
        for (Selectable u : highlighted) if (!now.contains(u)) u.setSelectionHighlight(0, 0, false);
        highlighted = now;
    }

    // ---- keyboard -----------------------------------------------------------------------------------

    @Override
    protected void onKey(KeyEvent e) {
        if (!e.isPressed()) return;
        int k = e.key();
        if (e.isShortcut() && !e.isShift() && (k == 'c' || k == 'C')) { if (copy()) e.consume(); return; }
        if (e.isShortcut() && !e.isShift() && (k == 'a' || k == 'A')) { selectAll(); e.consume(); return; }
        if (k == Keys.ESCAPE) { clearSelection(); return; } // not consumed: Escape may mean more out there
        if (!e.isShift() || focus == null || !units().contains(focus)) return;
        List<Selectable> units = units();
        int i = units.indexOf(focus);
        String t = focus.selectableText();
        if (k == Keys.LEFT) {
            if (focusOff > 0) focusOff -= focusOff > 1 && Character.isLowSurrogate(t.charAt(focusOff - 1)) ? 2 : 1;
            else if (i > 0) { focus = units.get(i - 1); focusOff = focus.selectableText().length(); }
        } else if (k == Keys.RIGHT) {
            if (focusOff < t.length()) focusOff += focusOff + 1 < t.length() && Character.isHighSurrogate(t.charAt(focusOff)) ? 2 : 1;
            else if (i + 1 < units.size()) { focus = units.get(i + 1); focusOff = 0; }
        } else if (k == Keys.UP || k == Keys.DOWN) {
            int dir = k == Keys.UP ? -1 : 1;
            float x = focus.caretX(focusOff);
            int to = focus.verticalMove(focusOff, dir, x);
            if (to >= 0) focusOff = to;
            else if (i + dir >= 0 && i + dir < units.size()) {
                Selectable next = units.get(i + dir);
                Component c = (Component) next;
                focusOff = next.offsetAt(x, dir < 0 ? c.getHeight() - 1 : 1);
                focus = next;
            } else focusOff = dir < 0 ? 0 : t.length();
        } else if (k == Keys.HOME) {
            focusOff = focus.lineAt(focusOff)[0];
        } else if (k == Keys.END) {
            focusOff = focus.lineAt(focusOff)[1];
        } else return;
        anchorRange = null;
        e.consume();
        apply();
        Component c = (Component) focus;
        c.scrollRectToVisible(new Rect(focus.caretX(focusOff), 0, 2, Math.min(c.getHeight(), 40)));
    }
}
