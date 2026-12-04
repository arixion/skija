package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Rect;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.theme.Colors;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A virtualized list of items with single or multiple selection, keyboard navigation and type-ahead. Only
 * visible rows are painted, so very long lists stay fast. Wrap it in a {@link ScrollPane}.
 */
public class ListView<T> extends Component {
    public enum SelectionMode { SINGLE, MULTIPLE }

    private final List<T> items = new ArrayList<>();
    private Function<T, String> textOf = Objects::toString;
    private Function<T, Icon> iconOf = t -> null;
    /** How far each row is indented (tree-like lists). */
    private Function<T, Float> indentOf = t -> 0f;
    /** Per row: null for no chevron, else whether it shows as expanded; clicking the chevron calls {@link #onDisclose}. */
    private Function<T, Boolean> disclosureOf = t -> null;
    private Consumer<T> onDisclose;
    private static final float CHEVRON = 18;
    private SelectionMode mode = SelectionMode.SINGLE;
    private final TreeSet<Integer> selected = new TreeSet<>();
    private int lead = -1, anchor = -1, hoverRow = -1;
    private float rowHeight = Metrics.ROW_HEIGHT;
    private int visibleRows = 8;
    private boolean activateOnClick;
    private final List<Consumer<List<T>>> selectionListeners = new ArrayList<>();
    private final List<Consumer<T>> activateListeners = new ArrayList<>();
    private Icon actionIcon;
    private BiConsumer<T, Rect> action;
    private boolean hoverAction;
    private String typeAhead = "";
    private long typeAheadTime;

    public ListView() { setFocusable(true); }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public ListView(T... items) { this(List.of(items)); }

    public ListView(List<T> items) { this(); setItems(items); }

    // ---- model ------------------------------------------------------------------------------------

    public List<T> getItems() { return List.copyOf(items); }

    public void setItems(List<T> newItems) {
        items.clear();
        items.addAll(newItems);
        selected.clear();
        lead = anchor = hoverRow = -1;
        revalidate();
        repaint();
        fireSelection();
    }

    public void addItem(T item) { items.add(item); revalidate(); repaint(); }

    public void removeItem(int index) {
        items.remove(index);
        TreeSet<Integer> s = new TreeSet<>();
        for (int i : selected) if (i < index) s.add(i); else if (i > index) s.add(i - 1);
        selected.clear();
        selected.addAll(s);
        if (lead >= items.size()) lead = items.size() - 1;
        revalidate();
        fireSelection();
    }

    public int size() { return items.size(); }

    public T get(int i) { return items.get(i); }

    public ListView<T> textOf(Function<T, String> f) { textOf = f; revalidate(); repaint(); return this; }

    public ListView<T> iconOf(Function<T, Icon> f) { iconOf = f; repaint(); return this; }

    /** Indents rows by {@code f(item)} pixels (children under their parent). */
    public ListView<T> indentOf(Function<T, Float> f) { indentOf = f; revalidate(); repaint(); return this; }

    /**
     * Shows a chevron before rows where {@code expanded(item)} isn't null (pointing down when true). Clicking it calls
     * {@code onToggle} without changing the selection; rows without one leave its space blank, so names line up.
     */
    public ListView<T> disclosure(Function<T, Boolean> expanded, Consumer<T> onToggle) {
        disclosureOf = expanded;
        onDisclose = onToggle;
        revalidate();
        repaint();
        return this;
    }

    /** The bounds of row {@code i}'s chevron, in this list's coordinates (null if it has none). */
    public Rect disclosureBounds(int i) {
        if (onDisclose == null || i < 0 || i >= items.size() || disclosureOf.apply(items.get(i)) == null) return null;
        return new Rect(6 + indentOf.apply(items.get(i)), i * rowHeight + (rowHeight - CHEVRON) / 2, CHEVRON, CHEVRON);
    }

    private boolean onDisclosure(float x, float y) {
        Rect r = disclosureBounds(rowAt(y));
        return r != null && x >= r.x() && x < r.right() && y >= r.y() && y < r.bottom();
    }

    public ListView<T> selectionMode(SelectionMode m) { mode = m; return this; }

    public ListView<T> visibleRows(int n) { visibleRows = n; revalidate(); return this; }

    public ListView<T> rowHeight(float h) { rowHeight = h; revalidate(); return this; }

    /**
     * Shows {@code icon} at the right end of the row under the pointer. Clicking it calls {@code onClick} with the item and the
     * icon's bounds (in this list's coordinates, e.g. to place a menu), without changing the selection.
     */
    public ListView<T> rowAction(Icon icon, BiConsumer<T, Rect> onClick) {
        actionIcon = icon;
        action = onClick;
        repaint();
        return this;
    }

    /** The bounds of row {@code i}'s action button, in this list's coordinates (null without a row action). */
    public Rect rowActionBounds(int i) {
        if (action == null || i < 0 || i >= items.size()) return null;
        float s = ACTION_SIZE;
        return new Rect(getWidth() - 6 - s, i * rowHeight + (rowHeight - s) / 2, s, s);
    }

    private static final float ACTION_SIZE = 22;

    private boolean onAction(float x, float y) {
        Rect r = rowActionBounds(rowAt(y));
        return r != null && x >= r.x() && x < r.right() && y >= r.y() && y < r.bottom();
    }

    /** Activate (fire {@link #onActivate}) on a single click instead of a double click (dropdowns). */
    ListView<T> activateOnClick(boolean b) { activateOnClick = b; return this; }

    public ScrollPane scrollable() { return new ScrollPane(this).trackWidth(true); }

    String text(T item) { return item == null ? "" : textOf.apply(item); }

    // ---- selection --------------------------------------------------------------------------------

    public int getSelectedIndex() { return lead >= 0 && selected.contains(lead) ? lead : selected.isEmpty() ? -1 : selected.first(); }

    public T getSelectedItem() { int i = getSelectedIndex(); return i < 0 ? null : items.get(i); }

    public List<Integer> getSelectedIndices() { return List.copyOf(selected); }

    public List<T> getSelectedItems() { return selected.stream().map(items::get).toList(); }

    public void setSelectedIndex(int i) {
        selected.clear();
        if (i >= 0 && i < items.size()) selected.add(i);
        lead = anchor = i;
        if (i >= 0) ensureVisible(i);
        repaint();
        fireSelection();
    }

    public void setSelectedItem(T item) { setSelectedIndex(items.indexOf(item)); }

    public void clearSelection() { setSelectedIndex(-1); }

    public void onSelectionChange(Consumer<List<T>> l) { selectionListeners.add(l); }

    /** Double-click or Enter on an item. */
    public void onActivate(Consumer<T> l) { activateListeners.add(l); }

    private void fireSelection() {
        List<T> s = getSelectedItems();
        for (var l : List.copyOf(selectionListeners)) l.accept(s);
    }

    private void fireActivate() {
        T item = lead >= 0 && lead < items.size() ? items.get(lead) : null;
        if (item != null) for (var l : List.copyOf(activateListeners)) l.accept(item);
    }

    private void moveTo(int i, boolean extend, boolean toggle) {
        if (items.isEmpty()) return;
        i = Math.max(0, Math.min(items.size() - 1, i));
        if (mode == SelectionMode.MULTIPLE && extend && anchor >= 0) {
            selected.clear();
            for (int k = Math.min(anchor, i); k <= Math.max(anchor, i); k++) selected.add(k);
        } else if (mode == SelectionMode.MULTIPLE && toggle) {
            if (!selected.remove(i)) selected.add(i);
            anchor = i;
        } else {
            selected.clear();
            selected.add(i);
            anchor = i;
        }
        lead = i;
        ensureVisible(i);
        repaint();
        fireSelection();
    }

    private void ensureVisible(int i) { scrollRectToVisible(new Rect(0, i * rowHeight, getWidth(), rowHeight)); }

    // ---- input ------------------------------------------------------------------------------------

    private int rowAt(float y) {
        int r = (int) Math.floor(y / rowHeight);
        return r >= 0 && r < items.size() ? r : -1;
    }

    @Override
    protected void onMouse(MouseEvent e) {
        switch (e.type()) {
            case MOVED, ENTERED -> {
                boolean ha = onAction(e.x(), e.y());
                if (ha != hoverAction) { hoverAction = ha; repaint(); }
                int r = rowAt(e.y()); if (r != hoverRow) { hoverRow = r; if (activateOnClick && r >= 0) { lead = r; selected.clear(); selected.add(r); } repaint(); } }
            case EXITED -> { hoverRow = -1; hoverAction = false; repaint(); }
            case PRESSED -> {
                int r = rowAt(e.y());
                if (r < 0) return;
                if (e.isLeft() && onAction(e.x(), e.y())) { action.accept(items.get(r), rowActionBounds(r)); e.consume(); return; }
                if (e.isLeft() && onDisclosure(e.x(), e.y())) { onDisclose.accept(items.get(r)); e.consume(); return; }
                if (e.isRight() && selected.contains(r)) return;
                if (!activateOnClick) moveTo(r, e.isShift(), e.isCtrl());
                if (e.isLeft() && e.clickCount() == 2 && !activateOnClick) fireActivate();
            }
            case CLICKED -> {
                if (activateOnClick && e.isLeft() && rowAt(e.y()) >= 0) { moveTo(rowAt(e.y()), false, false); fireActivate(); }
            }
            default -> {}
        }
    }

    @Override
    protected void onKey(KeyEvent e) {
        if (e.type() == KeyEvent.Type.TYPED && e.text() != null && !e.text().isBlank()) {
            long now = System.currentTimeMillis();
            typeAhead = (now - typeAheadTime < 800 ? typeAhead : "") + e.text().toLowerCase();
            typeAheadTime = now;
            int start = Math.max(0, lead);
            for (int k = 0; k < items.size(); k++) {
                int i = (start + k + (typeAhead.length() == 1 ? 1 : 0)) % items.size();
                if (text(items.get(i)).toLowerCase().startsWith(typeAhead)) { moveTo(i, false, false); break; }
            }
            e.consume();
            return;
        }
        if (!e.isPressed()) return;
        int page = Math.max(1, (int) (visibleRect().height() / rowHeight) - 1);
        boolean sh = e.isShift();
        switch (e.key()) {
            case Keys.DOWN -> moveTo(lead + 1, sh, false);
            case Keys.UP -> moveTo(lead < 0 ? 0 : lead - 1, sh, false);
            case Keys.HOME -> moveTo(0, sh, false);
            case Keys.END -> moveTo(items.size() - 1, sh, false);
            case Keys.PAGE_DOWN -> moveTo(lead + page, sh, false);
            case Keys.PAGE_UP -> moveTo(lead - page, sh, false);
            case Keys.ENTER -> { if (lead < 0) return; fireActivate(); }
            case Keys.RIGHT, Keys.LEFT -> {
                // expand / collapse the row's children, like a tree
                if (lead < 0 || onDisclose == null) return;
                Boolean open = disclosureOf.apply(items.get(lead));
                if (open == null || open == (e.key() == Keys.RIGHT)) return;
                onDisclose.accept(items.get(lead));
            }
            case Keys.SPACE -> { if (mode == SelectionMode.MULTIPLE && lead >= 0) moveTo(lead, false, true); else return; }
            case 'a' -> {
                if (!e.isCtrl() || mode != SelectionMode.MULTIPLE) return;
                for (int i = 0; i < items.size(); i++) selected.add(i);
                repaint();
                fireSelection();
            }
            default -> { return; }
        }
        e.consume();
    }

    @Override
    protected void onFocusChanged(boolean focused) { repaint(); }

    // ---- painting ---------------------------------------------------------------------------------

    @Override
    protected Size computePreferredSize() {
        float w = 80;
        var f = font();
        float lead = onDisclose != null ? CHEVRON + 2 : 0;
        for (int i = 0; i < Math.min(items.size(), 500); i++) w = Math.max(w, Style.textWidth(f, text(items.get(i))) + 24 + lead + indentOf.apply(items.get(i)));
        return new Size((float) Math.ceil(w + 22), Math.max(items.size(), 1) * rowHeight);
    }

    /** Preferred viewport height when wrapped in a scroll pane. */
    public float preferredViewportHeight() { return Math.min(items.size(), visibleRows) * rowHeight; }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        Rect vis = visibleRect();
        int first = Math.max(0, (int) (vis.y() / rowHeight)), last = Math.min(items.size() - 1, (int) (vis.bottom() / rowHeight));
        boolean focused = isFocusOwner() || activateOnClick;
        var f = font();
        for (int i = first; i <= last; i++) {
            float y = i * rowHeight;
            boolean sel = selected.contains(i);
            if (sel) g.color(focused ? t.selection() : t.selectionInactive()).fillRoundRect(3, y + 1, getWidth() - 6, rowHeight - 2, Metrics.SMALL_RADIUS);
            else if (i == hoverRow && isEnabledInHierarchy()) g.color(t.hoverRow()).fillRoundRect(3, y + 1, getWidth() - 6, rowHeight - 2, Metrics.SMALL_RADIUS);
            int fg = !isEnabledInHierarchy() ? t.disabledText() : sel && focused ? t.selectionText() : t.text();
            T item = items.get(i);
            float x = 10 + indentOf.apply(item);
            if (onDisclose != null) {
                Boolean open = disclosureOf.apply(item);
                if (open != null) {
                    Rect cr = disclosureBounds(i);
                    Icon chev = open ? dev.skui.core.icon.Icons.CHEVRON_DOWN : dev.skui.core.icon.Icons.CHEVRON_RIGHT;
                    chev.paint(g, cr.x() + (cr.width() - chev.width()) / 2, cr.y() + (cr.height() - chev.height()) / 2,
                            sel && focused ? fg : t.secondaryText());
                }
                x = 6 + indentOf.apply(item) + CHEVRON + 2;
            }
            Icon ic = iconOf.apply(item);
            if (ic != null) { ic.paint(g, x, y + (rowHeight - ic.height()) / 2, fg); x += ic.width() + 6; }
            float textRight = getWidth() - 8;
            if (action != null && i == hoverRow && isEnabledInHierarchy()) {
                Rect ar = rowActionBounds(i);
                textRight = ar.x() - 4;
                if (hoverAction && i == hoverRow) g.color(sel && focused ? Colors.withAlpha(t.selectionText(), 0x26) : t.controlHover())
                        .fillRoundRect(ar.x(), ar.y(), ar.width(), ar.height(), Metrics.SMALL_RADIUS);
                actionIcon.paint(g, ar.x() + (ar.width() - actionIcon.width()) / 2, ar.y() + (ar.height() - actionIcon.height()) / 2, fg);
            }
            Style.textClipped(g, f, fg, text(item), x, y, rowHeight, textRight - x);
            if (i == lead && isFocusVisible() && mode == SelectionMode.MULTIPLE)
                g.color(t.focusRing()).strokeWidth(1).drawRoundRect(3.5f, y + 1.5f, getWidth() - 7, rowHeight - 3, Metrics.SMALL_RADIUS);
        }
    }
}
