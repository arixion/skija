package dev.skui.core;

import dev.skui.core.geom.Size;
import dev.skui.core.layout.LayoutManager;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A component with children arranged by a {@link LayoutManager} (or by hand when it has none). */
public class Container extends Component {
    final List<Component> children = new ArrayList<>();
    private LayoutManager layout;
    private boolean valid;
    private boolean clipChildren = true;

    public Container() {}

    public Container(LayoutManager layout) { this.layout = layout; }

    public LayoutManager getLayout() { return layout; }

    public void setLayout(LayoutManager layout) { this.layout = layout; revalidate(); }

    public void setClipChildren(boolean clip) { clipChildren = clip; }

    public List<Component> getComponents() { return Collections.unmodifiableList(children); }

    public int getComponentCount() { return children.size(); }

    public Component getComponent(int i) { return children.get(i); }

    public <T extends Component> T add(T c) { return add(c, null, -1); }

    public <T extends Component> T add(T c, Object layoutData) { return add(c, layoutData, -1); }

    public <T extends Component> T add(T c, Object layoutData, int index) {
        if (c.parent != null) c.parent.remove(c);
        if (layoutData != null) c.setLayoutData(layoutData);
        if (index < 0 || index > children.size()) children.add(c); else children.add(index, c);
        c.parent = this;
        if (getRootPane() != null) notifyAdded(c);
        revalidate();
        repaint();
        return c;
    }

    public void remove(Component c) {
        if (!children.remove(c)) return;
        RootPane r = getRootPane();
        if (r != null) {
            r.componentHidden(c);
            notifyRemoved(c);
        }
        c.parent = null;
        revalidate();
        repaint();
    }

    public void removeAll() {
        for (Component c : List.copyOf(children)) remove(c);
    }

    static void notifyAdded(Component c) {
        c.addNotify();
        if (c instanceof Container k) for (Component ch : List.copyOf(k.children)) notifyAdded(ch);
    }

    static void notifyRemoved(Component c) {
        if (c instanceof Container k) for (Component ch : List.copyOf(k.children)) notifyRemoved(ch);
        c.removeNotify();
    }

    // ---- layout -----------------------------------------------------------------------------------

    public void invalidate() { valid = false; }

    public boolean isValid() { return valid; }

    /** Lays out this container (if needed) and all descendants. */
    public void validate() {
        if (!valid) {
            doLayout();
            valid = true;
        }
        for (Component c : children) if (c instanceof Container k && c.isVisible()) k.validate();
    }

    /** Positions children. The default delegates to the layout manager. */
    public void doLayout() {
        if (layout != null) layout.layout(this);
    }

    @Override
    protected Size computePreferredSize() {
        if (layout != null) return layout.preferredSize(this);
        float w = 0, h = 0;
        for (Component c : children) {
            if (!c.isVisible()) continue;
            w = Math.max(w, c.x + c.width);
            h = Math.max(h, c.y + c.height);
        }
        return new Size(w, h);
    }

    @Override
    protected float computeHeightForWidth(float width) {
        return layout != null ? layout.heightForWidth(this, width) : getPreferredSize().height();
    }

    @Override
    protected Size computeMinimumSize() {
        return layout != null ? layout.minimumSize(this) : Size.ZERO;
    }

    // ---- painting & hit testing ---------------------------------------------------------------------

    void paintChildren(Graphics g) {
        for (Component c : children) paintChild(g, c);
    }

    final void paintChild(Graphics g, Component c) {
        if (!c.isVisible() || c.width <= 0 || c.height <= 0) return;
        int save = g.save();
        g.translate(c.x, c.y);
        if (clipChildren) g.clipRect(0, 0, c.width, c.height);
        c.paintAll(g);
        g.restore(save);
    }

    /** The deepest visible component at a local point (this container if no child is hit). */
    public Component componentAt(float lx, float ly) {
        for (int i = children.size() - 1; i >= 0; i--) {
            Component c = children.get(i);
            if (!c.isVisible()) continue;
            float cx = lx - c.x, cy = ly - c.y;
            if (c.contains(cx, cy)) {
                return c instanceof Container k ? k.componentAt(cx, cy) : c;
            }
        }
        return this;
    }

    /** Children in tree order, for focus traversal. */
    void collectFocusable(List<Component> out) {
        for (Component c : children) {
            if (!c.isVisible()) continue;
            if (c.isFocusTraversable()) out.add(c);
            if (c instanceof Container k && !k.isFocusCycleLeaf()) k.collectFocusable(out);
        }
    }

    /** Containers that manage focus internally (e.g. a list) hide their children from Tab traversal. */
    protected boolean isFocusCycleLeaf() { return false; }
}
