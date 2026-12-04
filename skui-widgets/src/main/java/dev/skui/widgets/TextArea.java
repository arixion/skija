package dev.skui.widgets;

import dev.skui.core.geom.Size;
import dev.skui.render.Fonts;
import dev.skui.render.Graphics;

/** Multi-line plain-text editor. Put it in a {@link ScrollPane} (see {@link #scrollable()}). */
public class TextArea extends TextInput {
    private int rows = 5, columns = 30;

    public TextArea() { super(true); }

    public TextArea(String text) { this(); setText(text); }

    public TextArea(String text, int rows, int columns) { this(text); this.rows = rows; this.columns = columns; }

    /** Switches to a monospaced font (code, logs). */
    public TextArea monospace() { setFont(Fonts.mono(13.5f)); return this; }

    /** Wraps this area in a bordered scroll pane (tracking width when line wrap is on). */
    public ScrollPane scrollable() { return new ScrollPane(this).trackWidth(isLineWrap()); }

    /** Soft word wrap; use with {@link #scrollable()}. */
    public TextArea wrap(boolean w) { setLineWrap(w); return this; }

    public TextArea rows(int r) { rows = r; revalidate(); return this; }

    @Override
    protected float textRight() { return getWidth() - 8; }

    @Override
    protected float computeHeightForWidth(float width) {
        if (!isLineWrap()) return getPreferredSize().height();
        int n = lineStarts(width - textLeft() - 8 - 2).length;
        return (float) Math.ceil(Math.max(rows, n) * lineHeight() + 10);
    }

    @Override
    protected float textLeft() { return 8; }

    @Override
    protected float textTop() { return 5; }

    @Override
    protected Size computePreferredSize() {
        if (isLineWrap()) {
            float w = (float) Math.ceil(columns * font().measureTextWidth("n") + 24);
            return new Size(w, computeHeightForWidth(w));
        }
        int[] st = lineStarts();
        float w = columns * font().measureTextWidth("n");
        for (int l = 0; l < st.length; l++) w = Math.max(w, advances(lineText(l, st))[lineText(l, st).length()]);
        float h = Math.max(rows, st.length) * lineHeight();
        return new Size((float) Math.ceil(w + 24), (float) Math.ceil(h + 10));
    }

    @Override
    protected void paint(Graphics g) {
        if (!(getParent() != null && getParent().getParent() instanceof ScrollPane)) {
            Style.inputSurface(g, theme(), getWidth(), getHeight(), isFocusOwner(), isHovered());
        }
        paintText(g);
    }
}
