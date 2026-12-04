package dev.skui.widgets;

import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Size;
import dev.skui.platform.CursorShape;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Font;

/** A hyperlink-style clickable text. */
public class Link extends dev.skui.core.Component {
    private String text;
    private Runnable action;

    public Link(String text, Runnable action) {
        this.text = text;
        this.action = action;
        setFocusable(true);
        setCursor(CursorShape.POINTER);
    }

    public void setText(String t) { text = t; revalidate(); }

    public void setAction(Runnable a) { action = a; }

    @Override
    protected Size computePreferredSize() { return new Size(Style.textWidth(font(), text) + 4, 20); }

    @Override
    protected void onMouse(MouseEvent e) {
        if (e.type() == MouseEvent.Type.CLICKED && e.isLeft() && action != null) action.run();
    }

    @Override
    protected void onKey(KeyEvent e) {
        if ((e.is(Keys.ENTER) || e.is(Keys.SPACE)) && action != null) { action.run(); e.consume(); }
    }

    @Override
    protected void paint(Graphics g) {
        Font f = font();
        int c = isEnabledInHierarchy() ? theme().link() : theme().disabledText();
        Style.text(g, f, c, text, 2, 0, getHeight());
        if (isHovered()) {
            float base = g.centeredBaseline(0, getHeight()) + 2;
            g.color(c).strokeWidth(1).drawLine(2, base, 2 + Style.textWidth(f, text), base);
        }
        Style.focusRing(g, this, 3);
    }
}
