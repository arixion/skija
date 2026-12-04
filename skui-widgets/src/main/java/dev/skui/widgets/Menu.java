package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;

/**
 * A titled list of menu items. In a {@link MenuBar} it is the bar entry; inside another menu it is a
 * submenu that opens to the right.
 */
public class Menu extends MenuElement {
    final List<Component> items = new ArrayList<>();
    MenuPanel openPanel;

    public Menu(String text) { super(text, null); }

    public Menu(String text, Icon icon) { super(text, icon); }

    public <T extends Component> T add(T item) {
        items.add(item);
        return item;
    }

    public MenuItem add(String text, Runnable action) { return add(new MenuItem(text, action)); }

    public void addSeparator() { items.add(new MenuSeparator()); }

    public List<Component> getItems() { return List.copyOf(items); }

    boolean inMenuBar() { return getParent() instanceof MenuBar; }

    public boolean isOpen() { return openPanel != null && openPanel.popup != null && openPanel.popup.isOpen(); }

    @Override
    protected boolean hasSubmenu() { return true; }

    @Override
    void activate() { open(true); }

    /** Opens the menu's popup. {@code select}: arm the first item (keyboard). */
    void open(boolean select) {
        if (isOpen() || items.isEmpty()) return;
        MenuPanel p = new MenuPanel(items, this);
        openPanel = p;
        if (inMenuBar()) p.show(this, dev.skui.core.Popup.Placement.BELOW);
        else p.show(this, dev.skui.core.Popup.Placement.RIGHT);
        if (select) p.armFirst();
        repaint();
    }

    void close() {
        if (openPanel != null) { openPanel.close(); openPanel = null; }
        repaint();
    }

    @Override
    protected Size computePreferredSize() {
        if (inMenuBar()) return new Size((float) Math.ceil(Style.textWidth(font(), getText()) + 20), Metrics.CONTROL_HEIGHT);
        return super.computePreferredSize();
    }

    @Override
    protected void onMouse(MouseEvent e) {
        if (!inMenuBar()) {
            super.onMouse(e);
            if (e.type() == MouseEvent.Type.ENTERED && isEnabledInHierarchy()) open(false);
            return;
        }
        MenuBar bar = (MenuBar) getParent();
        switch (e.type()) {
            case PRESSED -> { if (e.isLeft()) { if (isOpen()) close(); else bar.openMenu(this, false); } }
            case ENTERED -> { if (bar.anyOpen() && !isOpen()) bar.openMenu(this, false); repaint(); }
            case EXITED -> repaint();
            default -> {}
        }
    }

    @Override
    protected void paint(Graphics g) {
        if (!inMenuBar()) { super.paint(g); return; }
        Theme t = theme();
        boolean active = isOpen() || isHovered();
        if (active) g.color(isOpen() ? t.controlPressed() : t.controlHover()).fillRoundRect(2, 3, getWidth() - 4, getHeight() - 6, Metrics.SMALL_RADIUS);
        Style.text(g, font(), Style.textColor(this), getText(), 10, 0, getHeight());
    }
}
