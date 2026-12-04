package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.Popup;
import dev.skui.core.RootPane;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.geom.Rect;
import dev.skui.core.layout.FlexLayout;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;
import dev.skui.core.geom.Insets;

import java.util.List;

/** The popup list showing a menu's items; handles hover arming, submenus and keyboard navigation. */
final class MenuPanel extends Container {
    final Menu owner; // null for context menus
    MenuElement armed;
    Popup popup;

    MenuPanel(List<Component> items, Menu owner) {
        super(FlexLayout.column(0).align(FlexLayout.Align.STRETCH));
        this.owner = owner;
        setPadding(new Insets(4, 0, 4, 0));
        for (Component c : items) add(c);
    }

    void show(Component anchor, Popup.Placement placement) {
        RootPane root = anchor.getRootPane();
        if (root == null) return;
        popup = root.showPopup(this, anchor, anchor.boundsInRoot(), placement, placement == Popup.Placement.BELOW ? 180 : 160);
        popup.keyTarget(this).onClose(() -> {
            closeSubmenu();
            if (owner != null) { owner.openPanel = null; owner.repaint(); }
            for (Component c : getComponents()) if (c instanceof Menu m) m.openPanel = null;
        });
    }

    void showAt(RootPane root, float rx, float ry) {
        popup = root.showPopup(this, null, new Rect(rx, ry, 1, 1), Popup.Placement.AT_POINT, 160);
        popup.keyTarget(this).onClose(this::closeSubmenu);
    }

    void close() { if (popup != null) popup.close(); }

    /** Closes the whole menu chain (after an item is chosen). */
    void closeAll() {
        RootPane r = getRootPane();
        if (r != null) r.closeAllPopups();
    }

    void closeSubmenu() {
        for (Component c : getComponents()) if (c instanceof Menu m && m.isOpen()) m.close();
    }

    void arm(MenuElement e, boolean byKeyboard) {
        if (armed == e) return;
        armed = e;
        for (Component c : getComponents()) if (c instanceof Menu m && m != e && m.isOpen()) m.close();
        repaint();
    }

    private List<MenuElement> armable() {
        return getComponents().stream().filter(c -> c instanceof MenuElement && c.isVisible() && c.isEnabledInHierarchy()).map(c -> (MenuElement) c).toList();
    }

    void armFirst() {
        List<MenuElement> a = armable();
        if (!a.isEmpty()) arm(a.getFirst(), true);
    }

    private void step(int dir) {
        List<MenuElement> a = armable();
        if (a.isEmpty()) return;
        int i = a.indexOf(armed);
        arm(a.get(i < 0 ? (dir > 0 ? 0 : a.size() - 1) : Math.floorMod(i + dir, a.size())), true);
    }

    /** The deepest open submenu panel gets keys first. */
    private MenuPanel openChild() {
        for (Component c : getComponents()) if (c instanceof Menu m && m.isOpen()) return m.openPanel;
        return null;
    }

    @Override
    protected void onKey(KeyEvent e) {
        MenuPanel child = openChild();
        if (child != null) {
            child.onKey(e);
            if (e.isConsumed()) return;
        }
        if (!e.isPressed()) { if (e.type() == KeyEvent.Type.TYPED) e.consume(); return; }
        switch (e.key()) {
            case Keys.DOWN -> step(1);
            case Keys.UP -> step(-1);
            case Keys.HOME -> { armed = null; step(1); }
            case Keys.END -> { armed = null; step(-1); }
            case Keys.ENTER, Keys.SPACE -> { if (armed != null) armed.activate(); }
            case Keys.RIGHT -> {
                if (armed instanceof Menu m) m.open(true);
                else if (owner != null && owner.getParent() instanceof MenuBar bar) bar.openAdjacent(owner, 1);
                else if (rootOwnerBar() != null) rootOwnerBar().openAdjacent(rootOwner(), 1);
            }
            case Keys.LEFT -> {
                if (owner != null && !owner.inMenuBar()) close();
                else if (owner != null && owner.getParent() instanceof MenuBar bar) bar.openAdjacent(owner, -1);
            }
            case Keys.ESCAPE -> {
                close();
                if (owner != null && owner.inMenuBar()) ((MenuBar) owner.getParent()).escaped();
            }
            default -> { return; }
        }
        e.consume();
    }

    private Menu rootOwner() {
        Menu m = owner;
        while (m != null && !m.inMenuBar() && m.getParent() instanceof MenuPanel p) m = p.owner;
        return m;
    }

    private MenuBar rootOwnerBar() {
        Menu m = rootOwner();
        return m != null && m.getParent() instanceof MenuBar b ? b : null;
    }

    @Override
    protected void paint(Graphics g) {
        g.color(theme().popupBackground()).fillRoundRect(0, 0, getWidth(), getHeight(), dev.skui.core.theme.Metrics.RADIUS);
    }
}
