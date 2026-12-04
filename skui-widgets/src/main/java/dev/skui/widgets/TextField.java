package dev.skui.widgets;

import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.render.Graphics;

/** Single-line text input. */
public class TextField extends TextInput {
    private int columns = 16;
    private Icon leadingIcon;

    public TextField() { super(false); }

    public TextField(String text) { this(); setText(text); }

    public TextField(String text, int columns) { this(text); this.columns = columns; }

    public static TextField withPlaceholder(String placeholder) {
        TextField f = new TextField();
        f.setPlaceholder(placeholder);
        return f;
    }

    public TextField columns(int c) { columns = c; revalidate(); return this; }

    /** Icon inside the field's left edge (e.g. a search magnifier). */
    public TextField leadingIcon(Icon i) { leadingIcon = i; repaint(); return this; }

    @Override
    protected Size computePreferredSize() {
        return new Size((float) Math.ceil(columns * font().measureTextWidth("n") + textLeft() + 8), Metrics.CONTROL_HEIGHT);
    }

    @Override
    protected Size computeMinimumSize() { return new Size(40, Metrics.CONTROL_HEIGHT); }

    @Override
    protected float textLeft() { return 8 + (leadingIcon != null ? leadingIcon.width() + 4 : 0); }

    @Override
    protected float textTop() { return (getHeight() - lineHeight()) / 2; }

    @Override
    protected float textRight() { return getWidth() - 8; }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        Style.inputSurface(g, t, getWidth(), getHeight(), isFocusOwner() && isEnabledInHierarchy(), isHovered());
        if (leadingIcon != null) leadingIcon.paint(g, 7, (getHeight() - leadingIcon.height()) / 2, t.secondaryText());
        int save = g.save();
        g.clipRect(textLeft() - 1, 1, textRight() - textLeft() + 2, getHeight() - 2);
        paintText(g);
        g.restore(save);
    }
}
