package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Rect;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icons;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.CursorShape;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Font;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A virtualized data grid: typed rows, columns defined by value functions, a fixed header that scrolls
 * horizontally with the body, click-to-sort, drag-to-resize columns, single/multiple row selection, keyboard
 * navigation, and inline editing (double-click, F2 or Enter) for columns with a setter. Boolean values are
 * shown as check marks and toggled with a click when editable.
 */
public class Table<R> extends Container {
    private static final float HEADER_H = 28;

    public enum Align { LEFT, CENTER, RIGHT }

    /** A column definition; configure fluently. */
    public static final class Column<R> {
        final String title;
        final Function<R, Object> value;
        float width = 120, minWidth = 40;
        Align align = Align.LEFT;
        BiConsumer<R, String> setter;
        Function<Object, String> format = v -> v == null ? "" : String.valueOf(v);
        Comparator<Object> comparator;
        boolean sortable = true;

        Column(String title, Function<R, Object> value) { this.title = title; this.value = value; }

        public String title() { return title; }

        public Column<R> width(float w) { width = w; return this; }
        public Column<R> align(Align a) { align = a; return this; }
        public Column<R> format(Function<Object, String> f) { format = f; return this; }
        public Column<R> sortable(boolean s) { sortable = s; return this; }
        public Column<R> comparator(Comparator<Object> c) { comparator = c; return this; }
        /** Makes cells editable; the setter receives the edited text ("true"/"false" for check cells). */
        public Column<R> editable(BiConsumer<R, String> s) { setter = s; return this; }
    }

    private final List<Column<R>> columns = new ArrayList<>();
    private final List<R> rows = new ArrayList<>();
    private int[] order = new int[0]; // view row -> model row
    private Column<R> sortColumn;
    private boolean sortAscending = true;
    private final TreeSet<Integer> selected = new TreeSet<>(); // view rows
    private int lead = -1, anchor = -1, hoverRow = -1;
    private boolean multiSelect = true, striped = true;
    private final float rowHeight = Metrics.ROW_HEIGHT;
    private final Header header = new Header();
    private final Body body = new Body();
    private final ScrollPane scroll = new ScrollPane(body).bordered(false);
    private final List<Consumer<List<R>>> selectionListeners = new ArrayList<>();
    private final List<Consumer<R>> activateListeners = new ArrayList<>();
    private TextField editor;
    private int editRow = -1;
    private Column<R> editCol;

    public Table() {
        add(header);
        add(scroll);
        scroll.onScrolled(header::repaint);
    }

    public Table(List<R> rows) { this(); setRows(rows); }

    /** Focuses the row area. */
    @Override
    public void requestFocus(boolean showRing) { body.requestFocus(showRing); }

    public Column<R> addColumn(String title, Function<R, Object> value) {
        Column<R> c = new Column<>(title, value);
        columns.add(c);
        revalidate();
        return c;
    }

    public List<Column<R>> getColumns() { return List.copyOf(columns); }

    public void setRows(List<R> list) {
        stopEditing(false);
        rows.clear();
        rows.addAll(list);
        selected.clear();
        lead = anchor = -1;
        resort();
        fireSelection();
    }

    public List<R> getRows() { return List.copyOf(rows); }

    public void addRow(R r) { rows.add(r); resort(); }

    /** Re-reads values (after rows changed in place) and re-sorts. */
    public void refresh() { resort(); }

    public Table<R> multiSelect(boolean b) { multiSelect = b; return this; }

    public Table<R> striped(boolean b) { striped = b; repaint(); return this; }

    public void onSelectionChange(Consumer<List<R>> l) { selectionListeners.add(l); }

    /** Double-click or Enter on a row with no editable column. */
    public void onActivate(Consumer<R> l) { activateListeners.add(l); }

    public R getSelectedRow() { return lead >= 0 && selected.contains(lead) ? rows.get(order[lead]) : selected.isEmpty() ? null : rows.get(order[selected.first()]); }

    public List<R> getSelectedRows() { return selected.stream().map(v -> rows.get(order[v])).toList(); }

    public void selectRow(R r) {
        for (int v = 0; v < order.length; v++) if (rows.get(order[v]) == r) { moveTo(v, false, false); return; }
    }

    // ---- sorting ----------------------------------------------------------------------------------

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compareValues(Object a, Object b) {
        if (a == null || b == null) return a == null ? (b == null ? 0 : -1) : 1;
        if (a instanceof Comparable ca && a.getClass().isInstance(b)) return ca.compareTo(b);
        return String.valueOf(a).compareToIgnoreCase(String.valueOf(b));
    }

    private void resort() {
        List<R> selRows = getSelectedRowsSafe();
        Integer[] idx = new Integer[rows.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        if (sortColumn != null) {
            Column<R> c = sortColumn;
            Comparator<Object> cmp = c.comparator != null ? c.comparator : Table::compareValues;
            Comparator<Integer> byValue = (x, y) -> cmp.compare(c.value.apply(rows.get(x)), c.value.apply(rows.get(y)));
            java.util.Arrays.sort(idx, sortAscending ? byValue : byValue.reversed());
        }
        order = new int[idx.length];
        for (int i = 0; i < idx.length; i++) order[i] = idx[i];
        selected.clear();
        for (int v = 0; v < order.length; v++) if (selRows.contains(rows.get(order[v]))) selected.add(v);
        if (lead >= order.length) lead = order.length - 1;
        body.revalidate();
        revalidate();
        repaint();
    }

    private List<R> getSelectedRowsSafe() {
        List<R> out = new ArrayList<>();
        for (int v : selected) if (v < order.length && order[v] < rows.size()) out.add(rows.get(order[v]));
        return out;
    }

    public void sortBy(Column<R> c, boolean ascending) {
        sortColumn = c;
        sortAscending = ascending;
        resort();
    }

    // ---- selection --------------------------------------------------------------------------------

    private void fireSelection() {
        List<R> s = getSelectedRows();
        for (Consumer<List<R>> l : List.copyOf(selectionListeners)) l.accept(s);
    }

    private void moveTo(int v, boolean extend, boolean toggle) {
        if (order.length == 0) return;
        v = Math.max(0, Math.min(order.length - 1, v));
        if (multiSelect && extend && anchor >= 0) {
            selected.clear();
            for (int k = Math.min(anchor, v); k <= Math.max(anchor, v); k++) selected.add(k);
        } else if (multiSelect && toggle) {
            if (!selected.remove(v)) selected.add(v);
            anchor = v;
        } else {
            selected.clear();
            selected.add(v);
            anchor = v;
        }
        lead = v;
        body.scrollRectToVisible(new Rect(scroll.scrollX(), v * rowHeight, 1, rowHeight));
        repaint();
        fireSelection();
    }

    // ---- geometry ---------------------------------------------------------------------------------

    private float[] columnX() {
        float[] xs = new float[columns.size() + 1];
        for (int i = 0; i < columns.size(); i++) xs[i + 1] = xs[i] + columns.get(i).width;
        // last column fills remaining viewport width
        float vw = scroll.viewportWidth();
        if (!columns.isEmpty() && xs[columns.size()] < vw) xs[columns.size()] = vw;
        return xs;
    }

    private int columnAt(float x) {
        float[] xs = columnX();
        for (int i = 0; i < columns.size(); i++) if (x >= xs[i] && x < xs[i + 1]) return i;
        return -1;
    }

    @Override
    protected Size computePreferredSize() {
        float w = 0;
        for (Column<R> c : columns) w += c.width;
        return new Size(Math.min(w + Metrics.SCROLLBAR + 2, 640), HEADER_H + Math.min(Math.max(order.length, 4), 12) * rowHeight + 2);
    }

    @Override
    protected Size computeMinimumSize() { return new Size(80, HEADER_H + 2 * rowHeight); }

    @Override
    public void doLayout() {
        header.setBounds(1, 1, getWidth() - 2, HEADER_H);
        scroll.setBounds(1, 1 + HEADER_H, getWidth() - 2, Math.max(0, getHeight() - HEADER_H - 2));
    }

    @Override
    protected void paint(Graphics g) {
        g.color(theme().inputBackground()).fillRoundRect(0, 0, getWidth(), getHeight(), Metrics.RADIUS);
    }

    @Override
    protected void paintOverlay(Graphics g) {
        Theme t = theme();
        boolean focused = body.hasFocusWithin();
        if (focused) g.color(t.accent()).strokeWidth(1.5f).drawRoundRect(0.75f, 0.75f, getWidth() - 1.5f, getHeight() - 1.5f, Metrics.RADIUS);
        else g.color(t.inputBorder()).strokeWidth(1).drawRoundRect(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, Metrics.RADIUS);
    }

    // ---- editing ----------------------------------------------------------------------------------

    public void startEditing(int viewRow, Column<R> col) {
        if (col == null || col.setter == null || viewRow < 0 || viewRow >= order.length) return;
        stopEditing(true);
        Object v = col.value.apply(rows.get(order[viewRow]));
        if (v instanceof Boolean b) { col.setter.accept(rows.get(order[viewRow]), String.valueOf(!b)); repaint(); return; }
        editRow = viewRow;
        editCol = col;
        editor = new TextField(col.format.apply(v));
        editor.onAction(() -> { stopEditing(true); body.requestFocus(); });
        editor.bindKey("Escape", () -> { stopEditing(false); body.requestFocus(); });
        editor.addFocusListener(f -> { if (!f) dev.skui.core.Skui.invokeLater(() -> stopEditing(true)); });
        float[] xs = columnX();
        int ci = columns.indexOf(col);
        body.add(editor);
        editor.setBounds(xs[ci], viewRow * rowHeight, xs[ci + 1] - xs[ci], rowHeight);
        editor.requestFocus(true);
        editor.selectAll();
    }

    public void stopEditing(boolean commit) {
        if (editor == null) return;
        TextField ed = editor;
        editor = null;
        if (commit && editRow < order.length) editCol.setter.accept(rows.get(order[editRow]), ed.getText());
        body.remove(ed);
        editRow = -1;
        editCol = null;
        if (commit) resort();
    }

    private Column<R> firstEditable() {
        for (Column<R> c : columns) if (c.setter != null) return c;
        return null;
    }

    // ---- header -----------------------------------------------------------------------------------

    private final class Header extends Component {
        private int resizing = -1, hoverCol = -1;
        private float grabX, startW;

        private int edgeAt(float x) {
            float[] xs = columnX();
            for (int i = 0; i < columns.size(); i++) {
                float edge = (i == columns.size() - 1 ? xs[i] + columns.get(i).width : xs[i + 1]);
                if (Math.abs(x - edge) <= 4) return i;
            }
            return -1;
        }

        @Override
        protected void onMouse(MouseEvent e) {
            float x = e.x() + scroll.scrollX();
            switch (e.type()) {
                case MOVED -> {
                    setCursor(edgeAt(x) >= 0 ? CursorShape.RESIZE_COL : null);
                    int h = columnAt(x);
                    if (h != hoverCol) { hoverCol = h; repaint(); }
                }
                case EXITED -> { hoverCol = -1; repaint(); }
                case PRESSED -> {
                    if (!e.isLeft()) return;
                    resizing = edgeAt(x);
                    if (resizing >= 0) { grabX = e.x(); startW = columns.get(resizing).width; }
                }
                case DRAGGED -> {
                    if (resizing < 0) return;
                    Column<R> c = columns.get(resizing);
                    c.width = Math.max(c.minWidth, startW + e.x() - grabX);
                    stopEditing(true);
                    body.revalidate();
                    Table.this.repaint();
                }
                case RELEASED -> resizing = -1;
                case CLICKED -> {
                    if (!e.isLeft() || edgeAt(x) >= 0) return;
                    int ci = columnAt(x);
                    if (ci < 0 || !columns.get(ci).sortable) return;
                    Column<R> c = columns.get(ci);
                    if (sortColumn != c) sortBy(c, true);
                    else if (sortAscending) sortBy(c, false);
                    else sortBy(null, true);
                }
                default -> {}
            }
        }

        @Override
        protected void paint(Graphics g) {
            Theme t = theme();
            g.color(t.headerBackground()).fillRect(0, 0, getWidth(), getHeight());
            g.color(t.gridLine()).fillRect(0, getHeight() - 1, getWidth(), 1);
            float[] xs = columnX();
            float off = -scroll.scrollX();
            Font f = Style.bold();
            for (int i = 0; i < columns.size(); i++) {
                Column<R> c = columns.get(i);
                float x = xs[i] + off, w = xs[i + 1] - xs[i];
                if (i == hoverCol && c.sortable) g.color(t.controlHover()).fillRect(x, 0, w, getHeight() - 1);
                float arrow = c == sortColumn ? 16 : 0;
                float tw = Style.textWidth(f, c.title);
                float tx = switch (c.align) { case LEFT -> x + 8; case CENTER -> x + (w - tw) / 2; case RIGHT -> x + w - 8 - tw - arrow; };
                Style.textClipped(g, f, t.secondaryText(), c.title, tx, 0, getHeight(), w - 16 - arrow);
                if (c == sortColumn) (sortAscending ? Icons.CHEVRON_UP : Icons.CHEVRON_DOWN).paint(g, Math.min(tx + tw + 2, x + w - 20), (getHeight() - 16) / 2, t.secondaryText());
                if (i < columns.size() - 1) g.color(t.gridLine()).fillRect(x + w - 1, 6, 1, getHeight() - 12);
            }
        }
    }

    // ---- body -------------------------------------------------------------------------------------

    private final class Body extends Container {
        Body() { setFocusable(true); }

        @Override
        protected Size computePreferredSize() {
            float w = 0;
            for (Column<R> c : columns) w += c.width;
            return new Size(w, order.length * rowHeight);
        }

        @Override
        public void doLayout() {}

        private int rowAt(float y) {
            int r = (int) Math.floor(y / rowHeight);
            return r >= 0 && r < order.length ? r : -1;
        }

        @Override
        protected void onMouse(MouseEvent e) {
            switch (e.type()) {
                case MOVED, ENTERED -> { int r = rowAt(e.y()); if (r != hoverRow) { hoverRow = r; repaint(); } }
                case EXITED -> { hoverRow = -1; repaint(); }
                case PRESSED -> {
                    int r = rowAt(e.y());
                    if (r < 0) { stopEditing(true); return; }
                    if (e.isRight() && selected.contains(r)) return;
                    if (!(selected.contains(r) && e.clickCount() == 2)) moveTo(r, e.isShift(), e.isCtrl());
                    int ci = columnAt(e.x());
                    Column<R> c = ci >= 0 ? columns.get(ci) : null;
                    if (e.isLeft() && c != null && c.setter != null && c.value.apply(rows.get(order[r])) instanceof Boolean && e.mods() == 0) {
                        startEditing(r, c);
                    } else if (e.isLeft() && e.clickCount() == 2) {
                        if (c != null && c.setter != null) startEditing(r, c);
                        else for (Consumer<R> l : List.copyOf(activateListeners)) l.accept(rows.get(order[r]));
                    }
                }
                default -> {}
            }
        }

        @Override
        protected void onKey(KeyEvent e) {
            if (!e.isPressed() || editor != null) return;
            int page = Math.max(1, (int) (scroll.viewportHeight() / rowHeight) - 1);
            boolean sh = e.isShift();
            switch (e.key()) {
                case Keys.DOWN -> moveTo(lead + 1, sh, false);
                case Keys.UP -> moveTo(lead < 0 ? 0 : lead - 1, sh, false);
                case Keys.PAGE_DOWN -> moveTo(lead + page, sh, false);
                case Keys.PAGE_UP -> moveTo(lead - page, sh, false);
                case Keys.HOME -> moveTo(0, sh, false);
                case Keys.END -> moveTo(order.length - 1, sh, false);
                case Keys.F2 -> startEditing(lead, firstEditable());
                case Keys.ENTER -> {
                    if (lead < 0) return;
                    if (firstEditable() != null) startEditing(lead, firstEditable());
                    else for (Consumer<R> l : List.copyOf(activateListeners)) l.accept(rows.get(order[lead]));
                }
                case 'a' -> {
                    if (!e.isCtrl() || !multiSelect) return;
                    for (int i = 0; i < order.length; i++) selected.add(i);
                    repaint();
                    fireSelection();
                }
                default -> { return; }
            }
            e.consume();
        }

        @Override
        protected void onFocusChanged(boolean f) { Table.this.repaint(); }

        @Override
        protected void paint(Graphics g) {
            Theme t = theme();
            Rect vis = visibleRect();
            int first = Math.max(0, (int) (vis.y() / rowHeight)), last = Math.min(order.length - 1, (int) (vis.bottom() / rowHeight));
            float[] xs = columnX();
            boolean focused = hasFocusWithin();
            Font f = font();
            for (int v = first; v <= last; v++) {
                float y = v * rowHeight;
                boolean sel = selected.contains(v);
                if (sel) g.color(focused ? t.selection() : t.selectionInactive()).fillRect(0, y, getWidth(), rowHeight);
                else if (v == hoverRow) g.color(t.hoverRow()).fillRect(0, y, getWidth(), rowHeight);
                else if (striped && v % 2 == 1) g.color(t.headerBackground()).fillRect(0, y, getWidth(), rowHeight);
                int fg = !isEnabledInHierarchy() ? t.disabledText() : sel && focused ? t.selectionText() : t.text();
                R row = rows.get(order[v]);
                for (int ci = 0; ci < columns.size(); ci++) {
                    if (xs[ci + 1] < vis.x() || xs[ci] > vis.right()) continue;
                    if (editor != null && v == editRow && columns.get(ci) == editCol) continue;
                    Column<R> c = columns.get(ci);
                    Object val = c.value.apply(row);
                    float x = xs[ci], w = xs[ci + 1] - xs[ci];
                    if (val instanceof Boolean b) {
                        float bx = c.align == Align.LEFT ? x + 8 : x + (w - 14) / 2, by = y + (rowHeight - 14) / 2;
                        if (b) {
                            g.color(sel && focused ? t.selectionText() : t.accent()).fillRoundRect(bx, by, 14, 14, 3);
                            g.color(sel && focused ? t.selection() : t.onAccent()).strokeWidth(1.75f).drawPolyline(bx + 3, by + 7.5f, bx + 6, by + 10.5f, bx + 11, by + 4);
                        } else g.color(t.inputBorder()).strokeWidth(1).drawRoundRect(bx + 0.5f, by + 0.5f, 13, 13, 3);
                        continue;
                    }
                    String s = c.format.apply(val);
                    float tw = Style.textWidth(f, s);
                    float tx = switch (c.align) { case LEFT -> x + 8; case CENTER -> x + (w - tw) / 2; case RIGHT -> x + w - 8 - Math.min(tw, w - 16); };
                    Style.textClipped(g, f, fg, s, tx, y, rowHeight, w - 16);
                }
                if (v == lead && isFocusVisible()) g.color(t.focusRing()).strokeWidth(1).drawRect(0.5f, y + 0.5f, getWidth() - 1, rowHeight - 1);
            }
        }
    }
}
