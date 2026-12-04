package dev.skui.widgets;

import dev.skui.core.theme.Theme;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;

/** One choice among {@link RadioMenuItem}s sharing a {@link Group}. */
public class RadioMenuItem extends MenuItem {
    /** Exclusive selection for radio menu items. */
    public static final class Group {
        final List<RadioMenuItem> items = new ArrayList<>();
        public RadioMenuItem selected() { for (RadioMenuItem i : items) if (i.selected) return i; return null; }
    }

    private final Group group;
    private boolean selected;

    public RadioMenuItem(String text, Group group, boolean selected, Runnable action) {
        super(text, action);
        this.group = group;
        group.items.add(this);
        if (selected) setSelected(true);
    }

    public boolean isSelected() { return selected; }

    public void setSelected(boolean s) {
        if (s) for (RadioMenuItem i : group.items) { i.selected = false; i.repaint(); }
        selected = s;
        repaint();
    }

    @Override
    void perform() {
        if (!isEnabled()) return;
        setSelected(true);
        super.perform();
    }

    @Override
    protected void paintLeading(Graphics g, Theme t, float x, float cy, int fg) {
        if (selected) g.color(fg).fillCircle(x + 8, cy, 3.5f);
    }
}
