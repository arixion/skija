package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.RootPane;
import dev.skui.core.event.KeyStroke;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Metrics;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;

/**
 * The window's menu bar (set with {@code Frame.setMenuBar}; by default it sits in the title bar). Registers
 * every item's accelerator with the window, opens menus on click, switches between them on hover, and opens
 * the first one with F10. When it is given less width than its menus need, it collapses into a single
 * hamburger menu whose entries open the menus as submenus.
 */
public class MenuBar extends Container {
    private final List<KeyStroke> registered = new ArrayList<>();
    private final Overflow overflow = new Overflow();
    private boolean collapsed;

    public MenuBar() {
        setPadding(new Insets(0, 2, 0, 2));
        super.add(overflow);
    }

    public Menu add(Menu m) { super.add(m); return m; }

    public Menu add(String text) { return add(new Menu(text)); }

    /** The real menus (not the hamburger). */
    List<Menu> allMenus() { return getComponents().stream().filter(c -> c instanceof Menu && c != overflow).map(c -> (Menu) c).toList(); }

    /** The menus currently shown in the bar: the real ones, or just the hamburger when collapsed. */
    List<Menu> menus() { return collapsed ? List.of(overflow) : allMenus(); }

    /** True when the bar is too narrow and shows a hamburger instead of its menus. */
    public boolean isCollapsed() { return collapsed; }

    private float fullWidth() {
        float w = getPadding().horizontal();
        for (Menu m : allMenus()) if (m.isVisible()) w += m.getPreferredSize().width();
        return w;
    }

    @Override
    public void doLayout() {
        boolean c = getWidth() + 0.5f < fullWidth();
        if (c != collapsed) {
            for (Menu m : allMenus()) if (m.isOpen()) m.close();
            if (overflow.isOpen()) overflow.close();
            collapsed = c;
        }
        float x = getPadding().left(), h = getHeight();
        if (collapsed) {
            overflow.setBounds(x, 0, overflow.getPreferredSize().width(), h);
            for (Menu m : allMenus()) m.setBounds(0, 0, 0, 0);
            return;
        }
        overflow.setBounds(0, 0, 0, 0);
        for (Menu m : allMenus()) {
            if (!m.isVisible()) continue;
            float w = m.getPreferredSize().width();
            m.setBounds(x, 0, w, h);
            x += w;
        }
    }

    @Override
    protected Size computeMinimumSize() {
        return new Size(overflow.getPreferredSize().width() + getPadding().horizontal(), Metrics.CONTROL_HEIGHT);
    }

    /** The hamburger shown when collapsed; its entries are the bar's menus, opened as submenus. */
    private final class Overflow extends Menu {
        Overflow() {
            super("");
            setTooltip("Menu");
        }

        @Override
        void open(boolean select) {
            items.clear();
            for (Menu m : allMenus()) {
                if (!m.isVisible()) continue;
                Menu proxy = new Menu(m.getText(), m.getIcon());
                proxy.items.addAll(m.items); // same item objects: actions, state and accelerators are shared
                items.add(proxy);
            }
            super.open(select);
        }

        @Override
        protected Size computePreferredSize() { return new Size(34, Metrics.CONTROL_HEIGHT); }

        @Override
        protected void paint(Graphics g) {
            dev.skui.core.theme.Theme t = theme();
            boolean active = isOpen() || isHovered();
            if (active) g.color(isOpen() ? t.controlPressed() : t.controlHover()).fillRoundRect(2, 3, getWidth() - 4, getHeight() - 6, Metrics.SMALL_RADIUS);
            dev.skui.core.icon.Icons.MENU.paint(g, (getWidth() - 16) / 2, (getHeight() - 16) / 2, Style.textColor(this));
        }
    }

    boolean anyOpen() { for (Menu m : menus()) if (m.isOpen()) return true; return false; }

    void openMenu(Menu m, boolean select) {
        for (Menu o : menus()) if (o != m && o.isOpen()) o.close();
        RootPane r = getRootPane();
        if (r != null) r.closeAllPopups();
        m.open(select);
    }

    void openAdjacent(Menu from, int dir) {
        List<Menu> ms = menus();
        int i = ms.indexOf(from);
        if (i < 0) return;
        openMenu(ms.get(Math.floorMod(i + dir, ms.size())), true);
    }

    void escaped() {}

    @Override
    protected Size computePreferredSize() {
        return new Size(fullWidth(), Metrics.CONTROL_HEIGHT + 2);
    }

    @Override
    protected void addNotify() {
        RootPane r = getRootPane();
        if (r == null) return;
        for (Menu m : allMenus()) register(r, m.items);
        KeyStroke f10 = KeyStroke.parse("F10");
        r.registerAccelerator(f10, () -> { if (!menus().isEmpty()) openMenu(menus().getFirst(), true); });
        registered.add(f10);
    }

    private void register(RootPane r, List<Component> items) {
        for (Component c : items) {
            if (c instanceof Menu sub) register(r, sub.items);
            else if (c instanceof MenuItem mi && mi.getAccelerator() != null) {
                r.registerAccelerator(mi.getAccelerator(), () -> { if (mi.isEnabled()) mi.perform(); });
                registered.add(mi.getAccelerator());
            }
        }
    }

    @Override
    protected void removeNotify() {
        RootPane r = getRootPane();
        if (r != null) for (KeyStroke k : registered) r.unregisterAccelerator(k);
        registered.clear();
    }

    @Override
    protected void paint(Graphics g) {
        // in its own row it gets a bottom rule; in the title bar it is part of the one surface
        if (!(getParent() instanceof dev.skui.core.TitleBar)) g.color(theme().separator()).fillRect(0, getHeight() - 1, getWidth(), 1);
    }
}
