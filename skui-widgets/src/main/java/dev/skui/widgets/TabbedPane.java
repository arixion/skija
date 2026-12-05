package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.icon.Icons;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Tabs along the top, one page visible at a time. Ctrl+Tab / Ctrl+PageDown cycle pages; tabs can be closable. */
public class TabbedPane extends Container {
    private static final float STRIP_H = 32;

    private record Tab(String title, Icon icon, Component page, boolean closable) {}

    private final List<Tab> tabs = new ArrayList<>();
    private int selected = -1;
    private final Strip strip = new Strip();
    private final List<Consumer<Integer>> listeners = new ArrayList<>();
    private Consumer<Integer> onClose;

    public TabbedPane() {
        add(strip);
        bindKey("Ctrl+Tab", () -> select(Math.floorMod(selected + 1, Math.max(1, tabs.size()))));
        bindKey("Ctrl+Shift+Tab", () -> select(Math.floorMod(selected - 1, Math.max(1, tabs.size()))));
        bindKey("Ctrl+PageDown", () -> select(Math.floorMod(selected + 1, Math.max(1, tabs.size()))));
        bindKey("Ctrl+PageUp", () -> select(Math.floorMod(selected - 1, Math.max(1, tabs.size()))));
    }

    public <T extends Component> T addTab(String title, T page) { return addTab(title, null, page, false); }

    public <T extends Component> T addTab(String title, Icon icon, T page, boolean closable) {
        tabs.add(new Tab(title, icon, page, closable));
        add(page);
        page.setVisible(false);
        if (selected < 0) select(0);
        revalidate();
        return page;
    }

    public void removeTab(int i) {
        Tab t = tabs.remove(i);
        remove(t.page);
        if (selected >= tabs.size()) selected = tabs.size() - 1;
        else if (i < selected) selected--;
        int s = selected;
        selected = -1;
        if (s >= 0) select(s);
        revalidate();
    }

    public int getTabCount() { return tabs.size(); }

    /** The index of the tab showing {@code page}, or -1. */
    public int indexOf(Component page) {
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).page == page) return i;
        return -1;
    }

    public String getTitle(int i) { return tabs.get(i).title; }

    public Component getPage(int i) { return tabs.get(i).page; }

    /** Renames a tab (an editor's file name, with a mark while it has unsaved changes). */
    public void setTitle(int i, String title) {
        Tab t = tabs.get(i);
        tabs.set(i, new Tab(title, t.icon, t.page, t.closable));
        revalidate();
        repaint();
    }

    public int getSelectedIndex() { return selected; }

    public Component getSelectedPage() { return selected < 0 ? null : tabs.get(selected).page; }

    public void select(int i) {
        if (i < 0 || i >= tabs.size() || i == selected) return;
        if (selected >= 0 && selected < tabs.size()) tabs.get(selected).page.setVisible(false);
        selected = i;
        tabs.get(i).page.setVisible(true);
        revalidate();
        repaint();
        for (Consumer<Integer> l : List.copyOf(listeners)) l.accept(i);
    }

    public void onTabChange(Consumer<Integer> l) { listeners.add(l); }

    /** Called when a closable tab's × is clicked; default removes it. */
    public void onTabClose(Consumer<Integer> handler) { onClose = handler; }

    private void requestClose(int i) {
        if (onClose != null) onClose.accept(i); else removeTab(i);
    }

    @Override
    protected Size computePreferredSize() {
        float w = strip.getPreferredSize().width(), h = 0;
        for (Tab t : tabs) { Size s = t.page.getPreferredSize(); w = Math.max(w, s.width()); h = Math.max(h, s.height()); }
        return new Size(w, h + STRIP_H);
    }

    @Override
    public void doLayout() {
        strip.setBounds(0, 0, getWidth(), STRIP_H);
        for (Tab t : tabs) t.page.setBounds(0, STRIP_H, getWidth(), Math.max(0, getHeight() - STRIP_H));
    }

    /** The row of tab headers. */
    private final class Strip extends Component {
        private int hover = -1, hoverClose = -1;

        Strip() { setFocusable(true); }

        private float tabWidth(Tab t) {
            return Style.textWidth(font(), t.title) + 24 + (t.icon != null ? t.icon.width() + 6 : 0) + (t.closable ? 20 : 0);
        }

        private int tabAt(float x) {
            float tx = 4;
            for (int i = 0; i < tabs.size(); i++) {
                float w = tabWidth(tabs.get(i));
                if (x >= tx && x < tx + w) return i;
                tx += w + 2;
            }
            return -1;
        }

        private boolean overClose(int i, float x) {
            if (i < 0 || !tabs.get(i).closable) return false;
            float tx = 4;
            for (int k = 0; k < i; k++) tx += tabWidth(tabs.get(k)) + 2;
            return x >= tx + tabWidth(tabs.get(i)) - 24;
        }

        @Override
        protected Size computePreferredSize() {
            float w = 8;
            for (Tab t : tabs) w += tabWidth(t) + 2;
            return new Size(w, STRIP_H);
        }

        @Override
        protected void onMouse(MouseEvent e) {
            int i = tabAt(e.x());
            switch (e.type()) {
                case MOVED, ENTERED -> { hover = i; hoverClose = overClose(i, e.x()) ? i : -1; repaint(); }
                case EXITED -> { hover = hoverClose = -1; repaint(); }
                case PRESSED -> {
                    if (i < 0) return;
                    if (e.isLeft() && !overClose(i, e.x())) select(i);
                    else if (e.button() == dev.skui.platform.PlatformEvent.MouseButton.MIDDLE && tabs.get(i).closable) requestClose(i);
                }
                case CLICKED -> { if (e.isLeft() && overClose(i, e.x())) requestClose(i); }
                default -> {}
            }
        }

        @Override
        protected void onKey(KeyEvent e) {
            if (e.is(Keys.RIGHT)) { select(Math.min(tabs.size() - 1, selected + 1)); e.consume(); }
            else if (e.is(Keys.LEFT)) { select(Math.max(0, selected - 1)); e.consume(); }
        }

        @Override
        protected void paint(Graphics g) {
            Theme t = theme();
            g.color(t.separator()).fillRect(0, getHeight() - 1, getWidth(), 1);
            float x = 4;
            for (int i = 0; i < tabs.size(); i++) {
                Tab tab = tabs.get(i);
                float w = tabWidth(tab);
                boolean sel = i == selected;
                if (!sel && i == hover) g.color(t.controlHover()).fillRoundRect(x, 4, w, getHeight() - 8, Metrics.SMALL_RADIUS);
                int fg = !isEnabledInHierarchy() ? t.disabledText() : sel ? t.text() : t.secondaryText();
                float tx = x + 12;
                if (tab.icon != null) { tab.icon.paint(g, tx, (getHeight() - tab.icon.height()) / 2, fg); tx += tab.icon.width() + 6; }
                Style.text(g, sel ? Style.bold() : font(), fg, tab.title, tx, 0, getHeight());
                if (tab.closable) {
                    float cx = x + w - 22, cy = (getHeight() - 16) / 2;
                    if (hoverClose == i) g.color(t.controlPressed()).fillRoundRect(cx, cy, 16, 16, 4);
                    if (sel || i == hover) {
                        int save = g.save();
                        g.translate(cx + 2, cy + 2);
                        g.canvas().scale(0.75f, 0.75f);
                        Icons.CLOSE.paint(g, 0, 0, fg);
                        g.restore(save);
                    }
                }
                if (sel) {
                    g.color(t.accent()).fillRoundRect(x + 8, getHeight() - 3, w - 16, 3, 1.5f);
                    if (isFocusVisible()) Style.focusRing(g, t, x + 2, 6, w - 4, getHeight() - 12, Metrics.SMALL_RADIUS);
                }
                x += w + 2;
            }
        }
    }
}
