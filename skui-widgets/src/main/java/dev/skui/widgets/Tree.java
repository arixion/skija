package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Rect;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.icon.Icons;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Font;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A virtualized, expandable hierarchy of {@link TreeNode}s with lazy loading, icons, single selection and
 * keyboard navigation (arrows expand/collapse and move between parent and child). Wrap in a {@link ScrollPane}.
 */
public class Tree<T> extends Component {
    private static final float INDENT = 16;
    private final TreeNode<T> root;
    private boolean showRoot = true;
    private Function<T, String> textOf = Objects::toString;
    private Function<TreeNode<T>, Icon> iconOf = n -> null;
    private final List<TreeNode<T>> visible = new ArrayList<>();
    private TreeNode<T> selected;
    private int hoverRow = -1;
    private final float rowHeight = Metrics.ROW_HEIGHT;
    private final List<Consumer<TreeNode<T>>> selectionListeners = new ArrayList<>(), activateListeners = new ArrayList<>();

    public Tree(TreeNode<T> root) {
        this.root = root;
        root.expanded = true;
        setFocusable(true);
        rebuild();
    }

    public Tree<T> showRoot(boolean b) { showRoot = b; rebuild(); return this; }

    public Tree<T> textOf(Function<T, String> f) { textOf = f; revalidate(); return this; }

    public Tree<T> iconOf(Function<TreeNode<T>, Icon> f) { iconOf = f; repaint(); return this; }

    public ScrollPane scrollable() { return new ScrollPane(this); }

    public TreeNode<T> getRoot() { return root; }

    public TreeNode<T> getSelectedNode() { return selected; }

    public void onSelectionChange(Consumer<TreeNode<T>> l) { selectionListeners.add(l); }

    /** Enter or double-click on a leaf. */
    public void onActivate(Consumer<TreeNode<T>> l) { activateListeners.add(l); }

    public void expand(TreeNode<T> n) { if (!n.isLeaf() && !n.expanded) { n.expanded = true; rebuild(); } }

    public void collapse(TreeNode<T> n) {
        if (!n.expanded) return;
        n.expanded = false;
        if (selected != null && isDescendant(selected, n) && selected != n) select(n);
        rebuild();
    }

    public void expandAll() { expandRec(root); rebuild(); }

    private void expandRec(TreeNode<T> n) { if (!n.isLeaf()) { n.expanded = true; for (TreeNode<T> c : n.children()) expandRec(c); } }

    /** Call after changing the node structure. */
    public void refresh() { rebuild(); }

    private boolean isDescendant(TreeNode<T> n, TreeNode<T> ancestor) {
        for (TreeNode<T> p = n; p != null; p = p.parent()) if (p == ancestor) return true;
        return false;
    }

    private void rebuild() {
        visible.clear();
        if (showRoot) add(root); else if (root.expanded) for (TreeNode<T> c : root.children()) add(c);
        revalidate();
        repaint();
    }

    private void add(TreeNode<T> n) {
        visible.add(n);
        if (n.expanded) for (TreeNode<T> c : n.children()) add(c);
    }

    private int level(TreeNode<T> n) { return n.depth() - (showRoot ? 0 : 1); }

    public void select(TreeNode<T> n) {
        if (n == selected) return;
        selected = n;
        int i = visible.indexOf(n);
        if (i >= 0) scrollRectToVisible(new Rect(0, i * rowHeight, 1, rowHeight));
        repaint();
        for (Consumer<TreeNode<T>> l : List.copyOf(selectionListeners)) l.accept(n);
    }

    private void activate(TreeNode<T> n) {
        if (!n.isLeaf()) { if (n.expanded) collapse(n); else expand(n); }
        else for (Consumer<TreeNode<T>> l : List.copyOf(activateListeners)) l.accept(n);
    }

    @Override
    protected Size computePreferredSize() {
        float w = 120;
        Font f = font();
        for (TreeNode<T> n : visible) w = Math.max(w, 12 + level(n) * INDENT + 20 + 20 + Style.textWidth(f, textOf.apply(n.value())) + 12);
        return new Size((float) Math.ceil(w), visible.size() * rowHeight);
    }

    @Override
    protected void onMouse(MouseEvent e) {
        int r = (int) Math.floor(e.y() / rowHeight);
        if (r < 0 || r >= visible.size()) r = -1;
        switch (e.type()) {
            case MOVED, ENTERED -> { if (r != hoverRow) { hoverRow = r; repaint(); } }
            case EXITED -> { hoverRow = -1; repaint(); }
            case PRESSED -> {
                if (r < 0) return;
                TreeNode<T> n = visible.get(r);
                float arrowX = 6 + level(n) * INDENT;
                if (e.isLeft() && !n.isLeaf() && e.x() >= arrowX && e.x() < arrowX + 18) { if (n.expanded) collapse(n); else expand(n); return; }
                select(n);
                if (e.isLeft() && e.clickCount() == 2) activate(n);
            }
            default -> {}
        }
    }

    @Override
    protected void onKey(KeyEvent e) {
        if (!e.isPressed()) return;
        int i = selected == null ? -1 : visible.indexOf(selected);
        switch (e.key()) {
            case Keys.DOWN -> { if (i + 1 < visible.size()) select(visible.get(i + 1)); }
            case Keys.UP -> { if (i > 0) select(visible.get(i - 1)); else if (i < 0 && !visible.isEmpty()) select(visible.getFirst()); }
            case Keys.HOME -> { if (!visible.isEmpty()) select(visible.getFirst()); }
            case Keys.END -> { if (!visible.isEmpty()) select(visible.getLast()); }
            case Keys.RIGHT -> {
                if (selected == null) return;
                if (!selected.isLeaf() && !selected.expanded) expand(selected);
                else if (selected.expanded && !selected.children().isEmpty()) select(selected.children().getFirst());
            }
            case Keys.LEFT -> {
                if (selected == null) return;
                if (selected.expanded && !selected.isLeaf()) collapse(selected);
                else if (selected.parent() != null && visible.contains(selected.parent())) select(selected.parent());
            }
            case Keys.ENTER -> { if (selected != null) activate(selected); }
            default -> { return; }
        }
        e.consume();
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        Rect vis = visibleRect();
        int first = Math.max(0, (int) (vis.y() / rowHeight)), last = Math.min(visible.size() - 1, (int) (vis.bottom() / rowHeight));
        boolean focused = isFocusOwner();
        Font f = font();
        for (int r = first; r <= last; r++) {
            TreeNode<T> n = visible.get(r);
            float y = r * rowHeight;
            boolean sel = n == selected;
            if (sel) g.color(focused ? t.selection() : t.selectionInactive()).fillRoundRect(3, y + 1, getWidth() - 6, rowHeight - 2, Metrics.SMALL_RADIUS);
            else if (r == hoverRow) g.color(t.hoverRow()).fillRoundRect(3, y + 1, getWidth() - 6, rowHeight - 2, Metrics.SMALL_RADIUS);
            int fg = !isEnabledInHierarchy() ? t.disabledText() : sel && focused ? t.selectionText() : t.text();
            float x = 6 + level(n) * INDENT;
            if (!n.isLeaf()) (n.expanded ? Icons.CHEVRON_DOWN : Icons.CHEVRON_RIGHT).paint(g, x, y + (rowHeight - 16) / 2, sel && focused ? fg : t.secondaryText());
            x += 20;
            Icon ic = iconOf.apply(n);
            if (ic != null) { ic.paint(g, x, y + (rowHeight - ic.height()) / 2, fg); x += ic.width() + 6; }
            Style.textClipped(g, f, fg, textOf.apply(n.value()), x, y, rowHeight, getWidth() - x - 8);
        }
    }
}
