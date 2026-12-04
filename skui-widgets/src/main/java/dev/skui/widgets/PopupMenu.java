package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Popup;
import dev.skui.core.RootPane;
import dev.skui.core.event.KeyStroke;

import java.util.ArrayList;
import java.util.List;

/**
 * A popup menu. Show it as a context menu at a point ({@link #show(Component, float, float)}), or as a dropdown
 * attached to a button ({@link #show(Component, Popup.Placement)}), e.g. a hamburger or avatar menu. Items may
 * include {@link Menu}s, which open as submenus, and plain components such as a header label.
 */
public class PopupMenu {
    private final List<Component> items = new ArrayList<>();
    private MenuPanel panel;
    private Runnable onClose;

    public <T extends Component> T add(T item) {
        items.add(item);
        return item;
    }

    public MenuItem add(String text, Runnable action) { return add(new MenuItem(text, action)); }

    public void addSeparator() { items.add(new MenuSeparator()); }

    public void show(Component invoker, float x, float y) {
        RootPane root = invoker.getRootPane();
        if (root == null) return;
        root.closeAllPopups();
        panel = new MenuPanel(items, null);
        panel.showAt(root, invoker.rootX() + x, invoker.rootY() + y);
        afterShow();
    }

    /** Opens the menu next to {@code anchor} (BELOW, ABOVE or RIGHT of it), flipping to stay inside the window. */
    public void show(Component anchor, Popup.Placement placement) {
        RootPane root = anchor.getRootPane();
        if (root == null) return;
        root.closeAllPopups();
        panel = new MenuPanel(items, null);
        panel.show(anchor, placement);
        afterShow();
    }

    private void afterShow() {
        MenuPanel p = panel;
        if (p.popup == null) return;
        Runnable inner = p.popup.onCloseAction();
        p.popup.onClose(() -> {
            if (inner != null) inner.run();
            if (panel == p) panel = null;
            if (onClose != null) onClose.run();
        });
    }

    /** Called whenever the menu closes (item chosen, Escape, or a click outside). */
    public PopupMenu onClose(Runnable r) { onClose = r; return this; }

    public boolean isOpen() { return panel != null && panel.popup != null && panel.popup.isOpen(); }

    public void close() { if (panel != null) panel.close(); }

    /** Opens the menu at {@code anchor} (root-pane coordinates), e.g. a button drawn by the window frame. */
    public void show(RootPane root, dev.skui.core.geom.Rect anchor, Popup.Placement placement) {
        root.closeAllPopups();
        panel = new MenuPanel(items, null);
        panel.popup = root.showPopup(panel, null, anchor, placement, 180);
        panel.popup.keyTarget(panel).onClose(panel::closeSubmenu);
        afterShow();
    }

    /** Opens the menu with the first item armed, for keyboard users. */
    public void showWithKeyboard(Component anchor, Popup.Placement placement) {
        show(anchor, placement);
        if (panel != null) panel.armFirst();
    }

    /**
     * Makes every item's accelerator (including those in submenus) work window-wide while the menu is closed,
     * the way a {@link MenuBar} does. Call once the invoker is in a window.
     */
    public void registerAccelerators(RootPane root) { register(root, items); }

    private static void register(RootPane r, List<Component> items) {
        for (Component c : items) {
            if (c instanceof Menu sub) register(r, sub.items);
            else if (c instanceof MenuItem mi && mi.getAccelerator() != null) {
                KeyStroke ks = mi.getAccelerator();
                r.registerAccelerator(ks, () -> { if (mi.isEnabled()) mi.perform(); });
            }
        }
    }

    /** Shows this menu on right-click over {@code c}. */
    public void attachTo(Component c) {
        c.addMouseListener(e -> {
            if (e.type() == dev.skui.core.event.MouseEvent.Type.PRESSED && e.isRight()) {
                show(c, e.x(), e.y());
                e.consume();
            }
        });
    }
}
