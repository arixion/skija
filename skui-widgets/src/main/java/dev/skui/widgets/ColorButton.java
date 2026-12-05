package dev.skui.widgets;

import dev.skui.core.Dialog;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Metrics;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A button showing a colour; clicking opens a {@link ColorChooser} dialog. */
public class ColorButton extends AbstractButton {
    private int color;
    private final List<Consumer<Integer>> listeners = new ArrayList<>();

    public ColorButton(int color) {
        super("", null);
        this.color = color;
        onAction(() -> ColorChooser.showDialog(Dialog.windowOf(this), "Pick a Colour", this.color, c -> { if (c != null) setColor(c); }));
    }

    public int getColor() { return color; }

    public void setColor(int c) {
        color = c;
        repaint();
        for (Consumer<Integer> l : List.copyOf(listeners)) l.accept(c);
    }

    public void onColorChange(Consumer<Integer> l) { listeners.add(l); }

    @Override
    protected Size computePreferredSize() { return new Size(44, Metrics.CONTROL_HEIGHT); }

    @Override
    protected void paint(Graphics g) {
        Style.controlSurface(g, theme(), getWidth(), getHeight(), Metrics.RADIUS, isHovered(), isArmed());
        int save = g.save();
        g.clipRoundRect(5, 5, getWidth() - 10, getHeight() - 10, 3);
        ColorChooser.checkerboard(g, 5, 5, getWidth() - 10, getHeight() - 10);
        g.color(color).fillRect(5, 5, getWidth() - 10, getHeight() - 10);
        g.restore(save);
        Style.focusRing(g, this, Metrics.RADIUS);
    }
}
