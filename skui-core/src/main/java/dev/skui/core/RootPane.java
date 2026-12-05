package dev.skui.core;

import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.KeyStroke;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.event.ScrollEvent;
import dev.skui.core.geom.Rect;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Cancellable;
import dev.skui.platform.CursorShape;
import dev.skui.platform.Keys;
import dev.skui.platform.PlatformEvent.MouseButton;
import dev.skui.render.Fonts;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.FilterBlurMode;
import io.github.humbleui.skija.FontStyle;
import io.github.humbleui.skija.MaskFilter;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.types.RRect;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Top of a window's component tree. Holds the menu bar, the content and the popup layer, and turns raw
 * pointer/keyboard input into component events: hit testing, hover, press capture, click counting, focus and
 * Tab traversal, key routing (popup → focus owner → ancestors → accelerators), wheel bubbling and tooltips.
 */
public class RootPane extends Container {
    private static final long MULTI_CLICK_MS = 400;
    private static final long TOOLTIP_DELAY_MS = 650;

    private final RootHost host;
    private Component content, menuBar;
    private boolean menuBarInTitleBar = true;
    private final TitleBar titleBar = new TitleBar();
    private final PopupLayer popupLayer = new PopupLayer();

    private Component focusOwner;
    private boolean focusVisible;
    private Component hoverTarget, captured;
    private MouseButton capturedButton;
    private float pointerX = -1, pointerY = -1;
    private long lastPressTime;
    private float lastPressX, lastPressY;
    private Component lastPressTarget;
    private MouseButton lastPressButton;
    private int clickCount;
    private boolean blocked, painting;
    private final Map<KeyStroke, Runnable> accelerators = new LinkedHashMap<>();

    // tooltips
    private Component tooltipOwner;
    private Popup tooltipPopup;
    private Cancellable tooltipTimer;

    public RootPane(RootHost host) {
        this.host = host;
        add(titleBar);
        Container.notifyAdded(titleBar);
        add(popupLayer);
        Container.notifyAdded(popupLayer);
    }

    public Theme theme() { return host.theme(); }

    public RootHost host() { return host; }

    public boolean isWindowActive() { return host.isActive(); }

    // ---- structure --------------------------------------------------------------------------------

    public Component getContent() { return content; }

    public void setContent(Component c) {
        if (content != null) remove(content);
        content = c;
        if (c != null) add(c, null, 0);
    }

    public Component getMenuBar() { return menuBar; }

    /**
     * Sets the menu bar. By default it lives in the window's title bar (compact, one surface); see
     * {@link #setMenuBarInTitleBar}.
     */
    public void setMenuBar(Component mb) {
        if (menuBar != null) {
            if (menuBar.getParent() == titleBar) titleBar.setMenuBar(null); else remove(menuBar);
        }
        menuBar = mb;
        if (mb == null) return;
        if (menuBarInTitleBar) titleBar.setMenuBar(mb); else add(mb, null, 0);
    }

    /** true (default): the menu bar sits in the title bar; false: in its own row below it. */
    public void setMenuBarInTitleBar(boolean b) {
        if (menuBarInTitleBar == b) return;
        Component mb = menuBar;
        setMenuBar(null);
        menuBarInTitleBar = b;
        setMenuBar(mb);
    }

    public boolean isMenuBarInTitleBar() { return menuBarInTitleBar; }

    /** Components shown in the window's title bar. It is laid out above the content, at negative y. */
    public TitleBar getTitleBar() { return titleBar; }

    /** Paints the title-bar components with the origin at the title bar's top-left. */
    public void paintTitleBar(Graphics g) {
        painting = true;
        int save = g.save();
        try {
            g.translate(titleBar.x, 0);
            titleBar.paintAll(g);
        } finally {
            g.restore(save);
            painting = false;
        }
    }

    /** Whether a point in the title bar (root coordinates, y &lt; 0) is on a title-bar component. */
    public boolean isTitleBarInteractive(float rx, float ry) {
        if (ry >= 0 || ry < -titleBar.height) return false;
        Component hit = componentAt(rx, ry);
        return hit != titleBar && titleBar.isAncestorOf(hit);
    }

    @Override
    public void doLayout() {
        float top = 0;
        titleBar.setBounds(0, -dev.skui.core.window.FrameWindow.TITLE_HEIGHT, width, dev.skui.core.window.FrameWindow.TITLE_HEIGHT);
        if (menuBar != null && menuBar.isVisible() && !menuBarInTitleBar) {
            float h = menuBar.getPreferredSize().height();
            menuBar.setBounds(0, 0, width, h);
            top = h;
        }
        if (content != null) content.setBounds(0, top, width, Math.max(0, height - top));
        popupLayer.setBounds(0, 0, width, height);
    }

    @Override
    protected Size computePreferredSize() {
        Size c = content != null ? content.getPreferredSize() : Size.ZERO;
        Size m = menuBar != null && menuBar.isVisible() && !menuBarInTitleBar ? menuBar.getPreferredSize() : Size.ZERO;
        return new Size(Math.max(c.width(), m.width()), c.height() + m.height());
    }

    /** Lays out and paints the whole tree; called by the window for every frame. */
    public void paintRoot(Graphics g, float w, float h) {
        painting = true;
        try {
            setBounds(0, 0, w, h);
            validate();
            popupLayer.reposition();
            paintAll(g);
        } finally {
            painting = false;
        }
    }

    void requestRepaint() { if (!painting) host.requestFrame(); }

    void requestLayout() { invalidate(); if (!painting) host.requestFrame(); }

    // ---- focus ------------------------------------------------------------------------------------

    public Component getFocusOwner() { return focusOwner; }

    public boolean isFocusVisible() { return focusVisible; }

    void setFocusOwner(Component c, boolean byKeyboard) {
        focusVisible = byKeyboard;
        if (c == focusOwner) { if (c != null) c.repaint(); return; }
        Component old = focusOwner;
        focusOwner = c;
        if (old != null) old.dispatchFocus(false);
        if (c != null) {
            c.dispatchFocus(true);
            if (byKeyboard) c.scrollRectToVisible(new Rect(0, 0, c.width, c.height));
            closePopupsLosingFocus(c);
        }
    }

    /**
     * A press inside one popup closes the auto-closing popups stacked above it (e.g. a picker opened from a
     * modal), except one whose owner was pressed: that owner toggles it itself.
     */
    private void closePopupsAbove(Component hit) {
        List<Popup> ps = List.copyOf(popupLayer.popups);
        int k = -1;
        for (int i = 0; i < ps.size(); i++) if (ps.get(i).content.isAncestorOf(hit)) k = i;
        for (int i = ps.size() - 1; i > k; i--) {
            Popup p = ps.get(i);
            if (!p.autoClose || !p.isOpen() || p.content.isAncestorOf(hit)) continue;
            if (p.owner != null && p.owner.isAncestorOf(hit)) continue;
            p.close();
        }
    }

    /** Auto-closing popups close when focus moves to a component that is neither inside them nor their owner. */
    private void closePopupsLosingFocus(Component focused) {
        for (Popup p : List.copyOf(popupLayer.popups)) {
            if (!p.autoClose || !p.isOpen()) continue;
            if (p.content.isAncestorOf(focused)) continue;
            if (p.owner != null && p.owner.isAncestorOf(focused)) continue;
            p.close();
        }
    }

    /** Moves focus to the next (or previous) focusable component in tree order. */
    public void transferFocus(boolean forward) {
        List<Component> order = new ArrayList<>();
        for (Component c : children) {
            if (c == popupLayer || !c.isVisible()) continue;
            if (c.isFocusTraversable()) order.add(c);
            if (c instanceof Container k && !k.isFocusCycleLeaf()) k.collectFocusable(order);
        }
        if (order.isEmpty()) return;
        int i = order.indexOf(focusOwner);
        int next = i < 0 ? (forward ? 0 : order.size() - 1) : Math.floorMod(i + (forward ? 1 : -1), order.size());
        setFocusOwner(order.get(next), true);
    }

    /** Forgets focus, hover and capture for a component that is being hidden, disabled or removed. */
    void componentHidden(Component c) {
        if (focusOwner != null && c.isAncestorOf(focusOwner)) {
            Component old = focusOwner;
            focusOwner = null;
            old.dispatchFocus(false);
        }
        if (captured != null && c.isAncestorOf(captured)) { captured.setPressed(false); captured = null; }
        if (hoverTarget != null && c.isAncestorOf(hoverTarget)) updateHover(null);
        if (tooltipOwner != null && c.isAncestorOf(tooltipOwner)) hideTooltip();
        if (dropTarget != null && c.isAncestorOf(dropTarget)) setDropTarget(null);
    }

    // ---- accelerators & modality ------------------------------------------------------------------

    /** Window-wide shortcut (menus register their accelerators here). */
    public void registerAccelerator(KeyStroke ks, Runnable action) { accelerators.put(ks, action); }

    public void unregisterAccelerator(KeyStroke ks) { accelerators.remove(ks); }

    /** While blocked (a modal dialog is open) the window ignores input. */
    public void setBlocked(boolean b) {
        blocked = b;
        if (b) { closeAllPopups(); hideTooltip(); }
    }

    public boolean isBlocked() { return blocked; }

    // ---- popups -----------------------------------------------------------------------------------

    /**
     * Shows {@code content} as a popup next to {@code anchor} (root coordinates), flipping or clamping to stay
     * inside the window. {@code minWidth} lets dropdowns match their combo box's width.
     */
    public Popup showPopup(Component content, Component owner, Rect anchor, Popup.Placement placement, float minWidth) {
        Popup p = new Popup(content, owner);
        Size s = content.getPreferredSize();
        float w = Math.max(s.width(), minWidth), h = s.height();
        float x, y;
        switch (placement) {
            case BELOW -> { x = anchor.x(); y = anchor.bottom() + 2; if (y + h > height && anchor.y() - h - 2 >= 0) y = anchor.y() - h - 2; }
            case ABOVE -> { x = anchor.x(); y = anchor.y() - h - 2; if (y < 0) y = anchor.bottom() + 2; }
            case RIGHT -> { x = anchor.right() - 2; y = anchor.y() - 4; if (x + w > width) x = anchor.x() - w + 2; }
            default -> { x = anchor.x(); y = anchor.y(); }
        }
        if (x + w > width) x = width - w - 4;
        if (y + h > height) y = Math.max(4, height - h - 4);
        h = Math.min(h, height - 8);
        content.setBounds(Math.max(4, x), Math.max(4, y), Math.min(w, width - 8), h);
        p.root = this;
        popupLayer.popups.add(p);
        popupLayer.add(content);
        repaint();
        return p;
    }

    void closePopup(Popup p) {
        if (!popupLayer.popups.remove(p)) return;
        popupLayer.remove(p.content);
        p.root = null;
        if (p.onClose != null) p.onClose.run();
        repaint();
    }

    public void closeAllPopups() {
        for (Popup p : List.copyOf(popupLayer.popups)) if (p.autoClose) p.close();
    }

    public List<Popup> getPopups() { return List.copyOf(popupLayer.popups); }

    /** True while a modal popup is open: the window behind it is blurred and takes no clicks, scrolls or drops. */
    public boolean modalOpen() {
        for (Popup p : popupLayer.popups) if (p.modal) return true;
        return false;
    }

    /** Last pointer position in root coordinates (for hover-sensitive behaviour such as pausing toasts). */
    public float getPointerX() { return pointerX; }
    public float getPointerY() { return pointerY; }

    /** How strongly the window is blurred behind a modal popup (Gaussian sigma, logical px). */
    private static final float MODAL_BLUR = 8;

    @Override
    void paintChildren(Graphics g) {
        int modal = -1;
        for (int i = 0; i < popupLayer.popups.size(); i++) if (popupLayer.popups.get(i).modal) modal = i;
        if (modal < 0) { super.paintChildren(g); return; }
        // the window, and popups below the modal one, are painted into a blurred layer
        try (io.github.humbleui.skija.ImageFilter f = io.github.humbleui.skija.ImageFilter.makeBlur(MODAL_BLUR, MODAL_BLUR,
                io.github.humbleui.skija.FilterTileMode.CLAMP);
             Paint blur = new Paint().setImageFilter(f)) {
            int save = g.canvas().saveLayer(io.github.humbleui.types.Rect.makeXYWH(0, 0, width, height), blur);
            for (Component c : children) if (c != popupLayer) paintChild(g, c);
            popupLayer.paintPopups(g, 0, modal);
            g.restore(save);
        }
        popupLayer.paintPopups(g, modal, popupLayer.popups.size());
    }

    /** Holds popup contents above everything else; only the popups themselves are hit-testable. */
    private final class PopupLayer extends Container {
        final List<Popup> popups = new ArrayList<>();

        PopupLayer() { setClipChildren(true); }

        @Override
        public boolean contains(float lx, float ly) {
            for (Popup p : popups) if (p.interactive && p.bounds().contains(lx, ly)) return true;
            return false;
        }

        @Override
        public Component componentAt(float lx, float ly) {
            for (int i = popups.size() - 1; i >= 0; i--) {
                Popup p = popups.get(i);
                if (!p.interactive || !p.bounds().contains(lx, ly)) continue;
                Component c = p.content;
                return c instanceof Container k ? k.componentAt(lx - c.x, ly - c.y) : c;
            }
            return this;
        }

        void reposition() {
            for (Popup p : popups) {
                Component c = p.content;
                if (p.positioner != null) {
                    Rect r = p.positioner.apply(new Size(width, height), c.getPreferredSize());
                    if (c.x != r.x() || c.y != r.y() || c.width != r.width() || c.height != r.height())
                        c.setBounds(r.x(), r.y(), r.width(), r.height());
                    continue;
                }
                Size s = c.getPreferredSize();
                float h = Math.min(Math.max(c.height, s.height()), height - 8);
                if (c.height != h) c.setBounds(c.x, c.y, c.width, h);
                if (c.y + c.height > height) c.setLocation(c.x, Math.max(4, height - c.height - 4));
                if (c.x + c.width > width) c.setLocation(Math.max(4, width - c.width - 4), c.y);
            }
        }

        @Override
        void paintChildren(Graphics g) { paintRange(g, 0, popups.size()); }

        /** Paints popups {@code from} (inclusive) to {@code to} (exclusive) in root coordinates. */
        void paintPopups(Graphics g, int from, int to) {
            if (!isVisible()) return;
            int save = g.save();
            g.translate(x, y);
            paintRange(g, from, to);
            g.restore(save);
        }

        /** Each popup in turn: its shadow, then its content. */
        private void paintRange(Graphics g, int from, int to) {
            for (int i = from; i < to; i++) {
                Popup p = popups.get(i);
                shadow(g, p);
                paintChild(g, p.content);
            }
        }

        // Popups are separated from the window by shadow alone (no outline): a soft drop shadow plus a tight
        // ambient one that defines the edge.
        private void shadow(Graphics g, Popup p) {
            if (!p.shadow) return;
            Theme t = theme();
            Rect b = p.bounds();
            try (MaskFilter blur = MaskFilter.makeBlur(FilterBlurMode.NORMAL, 9);
                 MaskFilter tight = MaskFilter.makeBlur(FilterBlurMode.NORMAL, 1.5f);
                 Paint paint = new Paint().setAntiAlias(true)) {
                g.canvas().drawRRect(RRect.makeXYWH(b.x(), b.y() + 4, b.width(), b.height(), Popup.radius()),
                        paint.setColor(t.shadow()).setMaskFilter(blur));
                g.canvas().drawRRect(RRect.makeXYWH(b.x(), b.y(), b.width(), b.height(), Popup.radius()),
                        paint.setColor(t.shadowAmbient()).setMaskFilter(tight));
            }
        }
    }

    // ---- pointer input ----------------------------------------------------------------------------

    public void pointerMoved(float rx, float ry, int mods) {
        pointerX = rx;
        pointerY = ry;
        if (captured != null) {
            deliver(captured, MouseEvent.Type.DRAGGED, rx, ry, capturedButton, clickCount, mods);
            return;
        }
        Component hit = componentAt(rx, ry);
        updateHover(hit);
        if (!blocked && hit != this && hit.isEnabledInHierarchy()) deliver(hit, MouseEvent.Type.MOVED, rx, ry, null, 0, mods);
        refreshCursor();
        updateTooltip(hit);
    }

    // ---- drag and drop (from other applications) -----------------------------------------------------

    private dev.skui.core.dnd.DragData drag;
    private Component dropTarget;

    /** A drag entered the window (root coordinates). */
    public void dragEntered(float rx, float ry, List<String> mimeTypes) {
        drag = new dev.skui.core.dnd.DragData(mimeTypes, List.of(), null);
        dragMoved(rx, ry);
    }

    public void dragMoved(float rx, float ry) {
        if (drag == null) return;
        setDropTarget(findDropTarget(rx, ry));
    }

    public void dragExited() {
        setDropTarget(null);
        drag = null;
    }

    /** The drag was dropped: hands the data to the target under the point, if any. */
    public void dropped(float rx, float ry, List<String> uris, String text) {
        List<String> mimes = drag != null ? drag.mimeTypes() : List.of();
        Component target = findDropTarget(rx, ry);
        setDropTarget(null);
        drag = null;
        if (target != null) target.getDropHandler().drop(new dev.skui.core.dnd.DragData(mimes, uris, text));
    }

    /** The component that would take the current drag at a point, or null. */
    public Component getDropTarget() { return dropTarget; }

    private Component findDropTarget(float rx, float ry) {
        if (blocked || drag == null) return null;
        Component hit = componentAt(rx, ry);
        // while a modal popup is open, only popups take drops
        if (modalOpen() && !popupLayer.isAncestorOf(hit)) return null;
        for (Component c = hit; c != null && c != this; c = c.getParent()) {
            if (c.getDropHandler() != null && c.isEnabledInHierarchy()) return c.getDropHandler().canAccept(drag) ? c : null;
        }
        return null;
    }

    private void setDropTarget(Component c) {
        if (c == dropTarget) return;
        if (dropTarget != null) dropTarget.setDropActive(false);
        dropTarget = c;
        if (c != null) c.setDropActive(true);
    }

    public void pointerExited() {
        pointerX = pointerY = -1;
        if (captured == null) updateHover(null);
        hideTooltip();
        host.setCursor(CursorShape.DEFAULT);
    }

    public void pointerButton(float rx, float ry, MouseButton button, boolean pressed, int mods) {
        pointerX = rx;
        pointerY = ry;
        if (blocked) return;
        if (pressed) {
            hideTooltip();
            if (captured != null) return; // second button while dragging
            if (!popupLayer.popups.isEmpty() && !popupLayer.contains(rx, ry)) {
                boolean anyAuto = false;
                for (Popup p : popupLayer.popups) anyAuto |= p.autoClose;
                if (anyAuto) {
                    closeAllPopups();
                    updateHover(componentAt(rx, ry));
                    return; // the click only dismisses the popup
                }
                if (modalOpen()) return; // the window behind a modal popup takes no clicks
            }
            Component hit = componentAt(rx, ry);
            if (hit == this || hit == popupLayer || !hit.isEnabledInHierarchy()) return;
            boolean inPopup = popupLayer.isAncestorOf(hit);
            if (inPopup) closePopupsAbove(hit);
            if (!inPopup) {
                Component f = hit;
                while (f != null && !f.isFocusTraversable()) f = f.parent;
                if (f != null) setFocusOwner(f, false);
                else if (focusVisible) { focusVisible = false; if (focusOwner != null) focusOwner.repaint(); }
            }
            long now = System.nanoTime() / 1_000_000;
            if (hit == lastPressTarget && button == lastPressButton && now - lastPressTime <= MULTI_CLICK_MS
                    && Math.abs(rx - lastPressX) < 5 && Math.abs(ry - lastPressY) < 5) clickCount++;
            else clickCount = 1;
            lastPressTime = now;
            lastPressX = rx;
            lastPressY = ry;
            lastPressTarget = hit;
            lastPressButton = button;
            captured = hit;
            capturedButton = button;
            hit.setPressed(true);
            deliver(hit, MouseEvent.Type.PRESSED, rx, ry, button, clickCount, mods);
        } else {
            if (captured == null || button != capturedButton) return;
            Component c = captured;
            captured = null;
            c.setPressed(false);
            deliver(c, MouseEvent.Type.RELEASED, rx, ry, button, clickCount, mods);
            Component hit = componentAt(rx, ry);
            if (c.isAncestorOf(hit) && c.isShowing()) deliver(c, MouseEvent.Type.CLICKED, rx, ry, button, clickCount, mods);
            updateHover(hit);
            refreshCursor();
        }
    }

    public void scroll(float rx, float ry, float dx, float dy, int mods) {
        if (blocked) return;
        if (modalOpen() && !popupLayer.contains(rx, ry)) return;
        hideTooltip();
        for (Component c = componentAt(rx, ry); c != null; c = c.parent) {
            if (!c.isEnabledInHierarchy()) continue;
            ScrollEvent e = new ScrollEvent(rx - c.rootX(), ry - c.rootY(), dx, dy, mods);
            c.dispatchScroll(e);
            if (e.isConsumed()) break;
        }
        // content moved under the pointer: refresh hover
        if (pointerX >= 0 && captured == null) updateHover(componentAt(pointerX, pointerY));
    }

    private void deliver(Component c, MouseEvent.Type type, float rx, float ry, MouseButton b, int count, int mods) {
        // ancestors' mouse filters first, outermost first
        java.util.ArrayDeque<Component> chain = null;
        for (Component a = c.parent; a != null; a = a.parent) {
            if (a.hasMouseFilters()) { if (chain == null) chain = new java.util.ArrayDeque<>(); chain.push(a); }
        }
        if (chain != null) {
            for (Component a : chain) {
                MouseEvent f = new MouseEvent(type, rx - a.rootX(), ry - a.rootY(), rx, ry, b, count, mods);
                a.filterMouse(c, f);
                if (f.isConsumed()) return;
            }
        }
        c.dispatchMouse(new MouseEvent(type, rx - c.rootX(), ry - c.rootY(), rx, ry, b, count, mods));
    }

    private void updateHover(Component hit) {
        if (hit == this || hit == popupLayer) hit = null;
        if (hit == hoverTarget) return;
        Component old = hoverTarget;
        hoverTarget = hit;
        Set<Component> now = new HashSet<>();
        for (Component c = hit; c != null; c = c.parent) now.add(c);
        for (Component c = old; c != null; c = c.parent) if (!now.contains(c)) c.setHovered(false);
        for (Component c : now) c.setHovered(true);
        if (old != null) { deliver(old, MouseEvent.Type.EXITED, pointerX, pointerY, null, 0, 0); old.repaint(); }
        if (hit != null) { deliver(hit, MouseEvent.Type.ENTERED, pointerX, pointerY, null, 0, 0); hit.repaint(); }
    }

    void refreshCursor() {
        if (pointerX < 0) return;
        Component c = captured != null ? captured : hoverTarget;
        CursorShape shape = null;
        for (; c != null && shape == null; c = c.parent) shape = c.isEnabledInHierarchy() ? c.getCursor() : null;
        host.setCursor(shape != null ? shape : CursorShape.DEFAULT);
    }

    // ---- keyboard ---------------------------------------------------------------------------------

    public void key(KeyEvent e) {
        if (blocked) return;
        if (e.type() == KeyEvent.Type.PRESSED) hideTooltip();
        // 1. topmost popup with a key target (open menu, dropdown)
        List<Popup> popups = popupLayer.popups;
        if (!popups.isEmpty()) {
            Popup top = popups.getLast();
            if (top.keyTarget != null) {
                top.keyTarget.dispatchKey(e);
                if (e.isConsumed()) return;
            }
            if (e.is(Keys.ESCAPE) && top.autoClose) { top.close(); e.consume(); return; }
        }
        // 2. focus owner and its ancestors (component handlers, listeners, bindings)
        for (Component c = focusOwner; c != null; c = c.parent) {
            if (!c.isEnabledInHierarchy()) continue;
            c.dispatchKey(e);
            if (e.isConsumed()) return;
        }
        if (e.type() != KeyEvent.Type.PRESSED) return;
        // 3. window accelerators
        for (Map.Entry<KeyStroke, Runnable> a : accelerators.entrySet()) {
            if (a.getKey().matches(e)) { a.getValue().run(); e.consume(); return; }
        }
        // 4. focus traversal
        if (e.key() == Keys.TAB && !e.isCtrl() && !e.isAlt()) {
            transferFocus(!e.isShift());
            e.consume();
        }
    }

    public void windowFocusChanged(boolean active) {
        if (!active) { hideTooltip(); closeAllPopups(); }
        repaint();
    }

    // ---- tooltips ---------------------------------------------------------------------------------

    private void updateTooltip(Component hit) {
        Component owner = null;
        for (Component c = hit; c != null && owner == null; c = c.parent) if (c.getTooltip() != null) owner = c;
        if (owner == tooltipOwner) return;
        boolean warm = tooltipPopup != null;
        hideTooltip();
        tooltipOwner = owner;
        if (owner == null) return;
        if (warm) showTooltip();
        else tooltipTimer = Skui.schedule(TOOLTIP_DELAY_MS, this::showTooltip);
    }

    private void showTooltip() {
        tooltipTimer = null;
        if (tooltipOwner == null || !tooltipOwner.isShowing() || pointerX < 0) return;
        Rect anchor = new Rect(pointerX, pointerY + 18, 1, 1);
        tooltipPopup = showPopup(new TooltipView(tooltipOwner.getTooltip()), tooltipOwner, anchor, Popup.Placement.AT_POINT, 0)
                .interactive(false).autoClose(false);
    }

    private void hideTooltip() {
        if (tooltipTimer != null) { tooltipTimer.cancel(); tooltipTimer = null; }
        if (tooltipPopup != null) { tooltipPopup.close(); tooltipPopup = null; }
        tooltipOwner = null;
    }

    /** The tooltip bubble. */
    private static final class TooltipView extends Component {
        private final String text;

        TooltipView(String text) {
            this.text = text;
            setFont(Fonts.ui(Metrics.SMALL_FONT_SIZE + 0.5f, FontStyle.NORMAL));
        }

        private static final float LINE = 18;

        @Override
        protected Size computePreferredSize() {
            String[] lines = text.split("\n", -1);
            float w = 0;
            for (String l : lines) w = Math.max(w, font().measureTextWidth(l));
            return new Size(w + 16, lines.length == 1 ? 24 : lines.length * LINE + 8);
        }

        @Override
        protected void paint(Graphics g) {
            Theme t = theme();
            g.color(t.tooltipBackground()).fillRoundRect(0, 0, width, height, Metrics.SMALL_RADIUS);
            g.font(font());
            g.color(t.tooltipText());
            String[] lines = text.split("\n", -1);
            if (lines.length == 1) { g.drawString(text, 8, g.centeredBaseline(0, height)); return; }
            for (int i = 0; i < lines.length; i++) g.drawString(lines[i], 8, g.centeredBaseline(4 + i * LINE, LINE));
        }
    }
}
