package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;
import dev.skui.core.layout.FlexLayout;
import dev.skui.core.layout.LayoutManager;
import dev.skui.core.theme.Metrics;
import dev.skui.render.Graphics;

/** A group box: a titled, bordered section (Swing's TitledBorder / Qt's QGroupBox). */
public class TitledPanel extends Container {
    private static final float TITLE_H = 24;
    private String title;

    public TitledPanel(String title) { this(title, FlexLayout.column(Metrics.GAP).align(FlexLayout.Align.STRETCH)); }

    public TitledPanel(String title, LayoutManager layout) {
        super(layout);
        this.title = title;
        setPadding(new Insets(TITLE_H + 6, 12, 12, 12));
    }

    public TitledPanel(String title, Component... content) {
        this(title);
        for (Component c : content) add(c);
    }

    public void setTitle(String t) { title = t; repaint(); }

    @Override
    protected Size computePreferredSize() {
        Size s = super.computePreferredSize();
        return new Size(Math.max(s.width(), Style.textWidth(Style.bold(), title) + 28), s.height());
    }

    @Override
    protected void paint(Graphics g) {
        g.color(theme().surface()).fillRoundRect(0, 4, getWidth(), getHeight() - 4, Metrics.RADIUS + 2);
        g.color(theme().separator()).strokeWidth(1).drawRoundRect(0.5f, 4.5f, getWidth() - 1, getHeight() - 5, Metrics.RADIUS + 2);
        Style.text(g, Style.bold(), Style.textColor(this), title, 12, 6, TITLE_H);
    }
}
