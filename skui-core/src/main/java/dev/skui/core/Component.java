package dev.skui.core;

import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.KeyStroke;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.event.ScrollEvent;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Rect;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.CursorShape;
import dev.skui.render.Fonts;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontStyle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Base of every UI element: bounds, visibility, enablement, focus, painting and input. Coordinates are
 * logical pixels; {@link #paint(Graphics)} and event coordinates are local to the component.
 */
public abstract class Component {
    Container parent;
    float x, y, width, height;
    private boolean visible = true, enabled = true, focusable;
    private Size preferredSize, minimumSize, maximumSize;
    private Object layoutData;
    private String tooltip, name;
    private CursorShape cursor;
    private Integer background;
    private Insets padding = Insets.ZERO;
    private Font font;
    private List<Consumer<MouseEvent>> mouseListeners;
    private List<Consumer<KeyEvent>> keyListeners;
    private List<Consumer<Boolean>> focusListeners;
    private Map<KeyStroke, Runnable> keyBindings;
    private final Map<String, Object> clientProperties = new LinkedHashMap<>(0);
    boolean hovered, pressed;
    boolean dropActive;
    private dev.skui.core.dnd.DropHandler dropHandler;

    // ---- geometry ---------------------------------------------------------------------------------

    public float getX() { return x; }
    public float getY() { return y; }
    public float getWidth() { return width; }
    public float getHeight() { return height; }
    public Rect getBounds() { return new Rect(x, y, width, height); }

    public void setBounds(float x, float y, float w, float h) {
        boolean resized = w != width || h != height;
        if (!resized && x == this.x && y == this.y) return;
        this.x = x;
        this.y = y;
        this.width = w;
        this.height = h;
        if (resized) onResized();
        repaint();
    }

    public void setSize(float w, float h) { setBounds(x, y, w, h); }

    public void setLocation(float x, float y) { setBounds(x, y, width, height); }

    /** Called after the size changed (before the next layout pass). */
    protected void onResized() { if (this instanceof Container c) c.invalidate(); }

    public boolean contains(float lx, float ly) { return lx >= 0 && ly >= 0 && lx < width && ly < height; }

    /** This component's origin in root-pane coordinates. */
    public float rootX() { float r = x; for (Container p = parent; p != null && !(p instanceof RootPane); p = p.parent) r += p.x; return r; }

    public float rootY() { float r = y; for (Container p = parent; p != null && !(p instanceof RootPane); p = p.parent) r += p.y; return r; }

    /** The part of this component not clipped away by its ancestors, in local coordinates (for virtualized painting). */
    public Rect visibleRect() {
        float l = 0, t = 0, r = width, b = height, ox = 0, oy = 0;
        Component c = this;
        for (Container p = parent; p != null; c = p, p = p.parent) {
            ox -= c.x;
            oy -= c.y;
            l = Math.max(l, ox);
            t = Math.max(t, oy);
            r = Math.min(r, ox + p.width);
            b = Math.min(b, oy + p.height);
        }
        return new Rect(l, t, Math.max(0, r - l), Math.max(0, b - t));
    }

    public Rect boundsInRoot() { return new Rect(rootX(), rootY(), width, height); }

    // ---- hierarchy --------------------------------------------------------------------------------

    public Container getParent() { return parent; }

    public RootPane getRootPane() {
        Component c = this;
        while (c != null && !(c instanceof RootPane)) c = c.parent;
        return (RootPane) c;
    }

    public boolean isAncestorOf(Component c) {
        for (Component p = c; p != null; p = p.parent) if (p == this) return true;
        return false;
    }

    /** Visible, enabled in hierarchy, and attached to a window. */
    public boolean isShowing() {
        for (Component c = this; c != null; c = c.parent) {
            if (!c.visible) return false;
            if (c instanceof RootPane) return true;
        }
        return false;
    }

    /** Called when this component (or an ancestor) is attached to a window. */
    protected void addNotify() {}

    /** Called when this component (or an ancestor) is detached from its window. */
    protected void removeNotify() {}

    // ---- properties -------------------------------------------------------------------------------

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public boolean isVisible() { return visible; }

    public void setVisible(boolean v) {
        if (visible == v) return;
        visible = v;
        if (!v) { RootPane r = getRootPane(); if (r != null) r.componentHidden(this); }
        if (parent != null) parent.revalidate();
        repaint();
    }

    public boolean isEnabled() { return enabled; }

    /** Enabled and every ancestor enabled. */
    public boolean isEnabledInHierarchy() {
        for (Component c = this; c != null; c = c.parent) if (!c.enabled) return false;
        return true;
    }

    public void setEnabled(boolean e) {
        if (enabled == e) return;
        enabled = e;
        if (!e) { RootPane r = getRootPane(); if (r != null) r.componentHidden(this); }
        repaint();
    }

    public boolean isFocusable() { return focusable; }
    public void setFocusable(boolean f) { focusable = f; }

    public boolean isFocusTraversable() { return focusable && isShowing() && isEnabledInHierarchy(); }

    public Object getLayoutData() { return layoutData; }
    public void setLayoutData(Object data) { layoutData = data; if (parent != null) parent.revalidate(); }

    public String getTooltip() { return tooltip; }
    public void setTooltip(String text) { tooltip = text; }

    public CursorShape getCursor() { return cursor; }
    public void setCursor(CursorShape c) { cursor = c; RootPane r = getRootPane(); if (r != null) r.refreshCursor(); }

    public Integer getBackground() { return background; }
    public void setBackground(Integer argb) { background = argb; repaint(); }

    public Insets getPadding() { return padding; }
    public void setPadding(Insets p) { padding = p; revalidate(); }

    public Font font() { return font != null ? font : Fonts.ui(Metrics.FONT_SIZE, FontStyle.NORMAL); }
    public void setFont(Font f) { font = f; revalidate(); }

    public void putClientProperty(String key, Object value) { clientProperties.put(key, value); }
    public Object getClientProperty(String key) { return clientProperties.get(key); }

    public boolean isHovered() { return hovered; }

    /** Makes this component a target for drags from other applications (null: not a target). */
    public void setDropHandler(dev.skui.core.dnd.DropHandler h) { dropHandler = h; }

    public dev.skui.core.dnd.DropHandler getDropHandler() { return dropHandler; }

    /** True while an accepted drag hovers over this component; paint a highlight for it. */
    public boolean isDropActive() { return dropActive; }

    final void setDropActive(boolean a) {
        if (dropActive == a) return;
        dropActive = a;
        repaint();
    }
    public boolean isPressed() { return pressed; }

    public Theme theme() {
        RootPane r = getRootPane();
        return r != null ? r.theme() : Theme.light();
    }

    // ---- sizing -----------------------------------------------------------------------------------

    public Size getPreferredSize() { return preferredSize != null ? preferredSize : computePreferredSize(); }
    public void setPreferredSize(Size s) { preferredSize = s; revalidate(); }
    public void setPreferredSize(float w, float h) { setPreferredSize(new Size(w, h)); }

    public Size getMinimumSize() { return minimumSize != null ? minimumSize : computeMinimumSize(); }
    public void setMinimumSize(Size s) { minimumSize = s; revalidate(); }

    public Size getMaximumSize() { return maximumSize != null ? maximumSize : Size.UNBOUNDED; }
    public void setMaximumSize(Size s) { maximumSize = s; revalidate(); }

    protected Size computePreferredSize() { return new Size(padding.horizontal(), padding.vertical()); }

    /**
     * Preferred height when given exactly {@code width} (text that wraps, columns of wrapping text). Layouts that
     * know a child's width ask this instead of {@link #getPreferredSize()}'s height.
     */
    public float heightForWidth(float width) {
        if (preferredSize != null) return preferredSize.height();
        return computeHeightForWidth(width);
    }

    protected float computeHeightForWidth(float width) { return getPreferredSize().height(); }

    protected boolean hasExplicitPreferredSize() { return preferredSize != null; }

    protected Size computeMinimumSize() { return Size.ZERO; }

    // ---- painting ---------------------------------------------------------------------------------

    /** Paints this component and (for containers) its children. Called with the origin at the component. */
    public final void paintAll(Graphics g) {
        if (!visible || width <= 0 || height <= 0) return;
        int save = enabled ? g.save() : g.pushOpacity(0.45f);
        try {
            if (background != null) g.color(background).fillRect(0, 0, width, height);
            paint(g);
            if (this instanceof Container c) c.paintChildren(g);
            paintOverlay(g);
        } finally {
            g.restore(save);
        }
    }

    /** Paints the component's own content. */
    protected void paint(Graphics g) {}

    /** Paints on top of children (focus rings, overlays). */
    protected void paintOverlay(Graphics g) {}

    public void repaint() {
        RootPane r = getRootPane();
        if (r != null) r.requestRepaint();
    }

    /** Marks layout dirty up to the root and schedules a frame. */
    public void revalidate() {
        if (this instanceof Container c) c.invalidate();
        for (Container p = parent; p != null; p = p.parent) p.invalidate();
        RootPane r = getRootPane();
        if (r != null) r.requestLayout();
    }

    // ---- input ------------------------------------------------------------------------------------

    public void addMouseListener(Consumer<MouseEvent> l) {
        if (mouseListeners == null) mouseListeners = new ArrayList<>();
        mouseListeners.add(l);
    }

    public void addKeyListener(Consumer<KeyEvent> l) {
        if (keyListeners == null) keyListeners = new ArrayList<>();
        keyListeners.add(l);
    }

    /** Notified with {@code true}/{@code false} when focus is gained/lost. */
    public void addFocusListener(Consumer<Boolean> l) {
        if (focusListeners == null) focusListeners = new ArrayList<>();
        focusListeners.add(l);
    }

    /** Binds a key stroke while focus is on this component or inside it. */
    public void bindKey(KeyStroke ks, Runnable action) {
        if (keyBindings == null) keyBindings = new LinkedHashMap<>();
        keyBindings.put(ks, action);
    }

    public void bindKey(String ks, Runnable action) { bindKey(KeyStroke.parse(ks), action); }

    private List<java.util.function.BiConsumer<Component, MouseEvent>> mouseFilters;

    /**
     * Sees every mouse event bound for a descendant (with coordinates relative to this component) before the
     * descendant does; the filter gets the target too. Consuming the event stops it there. Lets a container add
     * behaviour over its whole area, such as text selection that starts on any child.
     */
    public void addMouseFilter(java.util.function.BiConsumer<Component, MouseEvent> filter) {
        if (mouseFilters == null) mouseFilters = new ArrayList<>();
        mouseFilters.add(filter);
    }

    final boolean hasMouseFilters() { return mouseFilters != null; }

    final void filterMouse(Component target, MouseEvent e) {
        for (BiConsumer<Component, MouseEvent> f : List.copyOf(mouseFilters)) { if (e.isConsumed()) break; f.accept(target, e); }
    }

    protected void onMouse(MouseEvent e) {}

    protected void onKey(KeyEvent e) {}

    protected void onScroll(ScrollEvent e) {}

    protected void onFocusChanged(boolean focused) {}

    protected void onHoverChanged(boolean hovered) {}

    final void dispatchMouse(MouseEvent e) {
        onMouse(e);
        if (mouseListeners != null) for (Consumer<MouseEvent> l : List.copyOf(mouseListeners)) { if (e.isConsumed()) break; l.accept(e); }
    }

    final void dispatchKey(KeyEvent e) {
        onKey(e);
        if (!e.isConsumed() && keyListeners != null) for (Consumer<KeyEvent> l : List.copyOf(keyListeners)) { if (e.isConsumed()) break; l.accept(e); }
        if (!e.isConsumed() && keyBindings != null) {
            for (Map.Entry<KeyStroke, Runnable> b : keyBindings.entrySet()) {
                if (b.getKey().matches(e)) { b.getValue().run(); e.consume(); break; }
            }
        }
    }

    final void dispatchScroll(ScrollEvent e) { onScroll(e); }

    final void dispatchFocus(boolean focused) {
        onFocusChanged(focused);
        if (focusListeners != null) for (Consumer<Boolean> l : List.copyOf(focusListeners)) l.accept(focused);
        repaint();
    }

    final void setHovered(boolean h) {
        if (hovered == h) return;
        hovered = h;
        onHoverChanged(h);
    }

    final void setPressed(boolean p) {
        if (pressed == p) return;
        pressed = p;
        repaint();
    }

    // ---- focus ------------------------------------------------------------------------------------

    public boolean isFocusOwner() {
        RootPane r = getRootPane();
        return r != null && r.getFocusOwner() == this;
    }

    /** True if this component or a descendant owns focus. */
    public boolean hasFocusWithin() {
        RootPane r = getRootPane();
        return r != null && r.getFocusOwner() != null && isAncestorOf(r.getFocusOwner());
    }

    /** Whether to draw a focus ring: focused, and focus last moved by keyboard. */
    public boolean isFocusVisible() {
        RootPane r = getRootPane();
        return r != null && r.getFocusOwner() == this && r.isFocusVisible() && r.isWindowActive();
    }

    /** Asks the nearest enclosing {@link ScrollHost} to bring a local rectangle of this component into view. */
    public void scrollRectToVisible(Rect r) {
        Component c = this;
        Rect local = r;
        for (Container p = parent; p != null; c = p, p = p.parent) {
            if (p instanceof ScrollHost sh) { sh.scrollToVisible(this, r); return; }
            local = local.translate(c.x, c.y);
        }
    }

    public void requestFocus() { requestFocus(false); }

    /** {@code showRing}: focus moved by keyboard, so draw the focus ring. */
    public void requestFocus(boolean showRing) {
        RootPane r = getRootPane();
        if (r != null) r.setFocusOwner(this, showRing);
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + (name != null ? "[" + name + "]" : "") + "@" + x + "," + y + " " + width + "x" + height;
    }
}
