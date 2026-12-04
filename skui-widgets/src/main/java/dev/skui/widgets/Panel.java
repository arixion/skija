package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.geom.Insets;
import dev.skui.core.layout.FlexLayout;
import dev.skui.core.layout.LayoutManager;
import dev.skui.core.theme.Metrics;
import dev.skui.render.Graphics;

/** General-purpose container. Optionally paints a rounded "card" surface. */
public class Panel extends Container {
    private boolean card;

    public Panel() { this(FlexLayout.column(Metrics.GAP)); }

    public Panel(LayoutManager layout) { super(layout); }

    public static Panel row(float gap, Component... cs) {
        Panel p = new Panel(FlexLayout.row(gap).align(FlexLayout.Align.CENTER));
        for (Component c : cs) p.add(c);
        return p;
    }

    public static Panel column(float gap, Component... cs) {
        Panel p = new Panel(FlexLayout.column(gap).align(FlexLayout.Align.STRETCH));
        for (Component c : cs) p.add(c);
        return p;
    }

    public Panel padding(float all) { setPadding(Insets.of(all)); return this; }

    /** Paints a raised surface with a hairline border. */
    public Panel card() { card = true; if (getPadding().equals(Insets.ZERO)) setPadding(Insets.of(12)); repaint(); return this; }

    @Override
    protected void paint(Graphics g) {
        if (!card) return;
        g.color(theme().surface()).fillRoundRect(0, 0, getWidth(), getHeight(), Metrics.RADIUS + 2);
        g.color(theme().separator()).strokeWidth(1).drawRoundRect(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, Metrics.RADIUS + 2);
    }
}
