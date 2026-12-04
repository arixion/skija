package dev.skui.widgets;

import dev.skui.core.icon.Icons;
import dev.skui.core.theme.Theme;
import dev.skui.render.Graphics;

import java.util.function.Consumer;

/** A menu item with a check mark. */
public class CheckMenuItem extends MenuItem {
    private boolean selected;
    private Consumer<Boolean> onChange;

    public CheckMenuItem(String text, boolean selected) {
        super(text);
        this.selected = selected;
    }

    public boolean isSelected() { return selected; }

    public void setSelected(boolean s) { selected = s; repaint(); }

    public CheckMenuItem onChange(Consumer<Boolean> l) { onChange = l; return this; }

    @Override
    void perform() {
        if (!isEnabled()) return;
        selected = !selected;
        if (onChange != null) onChange.accept(selected);
        super.perform();
    }

    @Override
    protected void paintLeading(Graphics g, Theme t, float x, float cy, int fg) {
        if (selected) Icons.CHECK.paint(g, x, cy - 8, fg);
    }
}
