package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icons;
import dev.skui.core.theme.Metrics;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;

/** A collapsible section: a clickable header that shows or hides its content (accordion / Qt QToolBox page). */
public class Expander extends Container {
    private static final float HEADER = 30;
    private final Header header = new Header();
    private final Component content;
    private boolean expanded;
    private String title;

    public Expander(String title, Component content, boolean expanded) {
        this.title = title;
        this.content = content;
        add(header);
        add(content);
        setExpanded(expanded);
    }

    public boolean isExpanded() { return expanded; }

    public void setExpanded(boolean e) {
        expanded = e;
        content.setVisible(e);
        revalidate();
        repaint();
    }

    @Override
    protected Size computePreferredSize() {
        Size c = expanded ? content.getPreferredSize() : Size.ZERO;
        return new Size(Math.max(c.width() + 16, Style.textWidth(Style.bold(), title) + 40), HEADER + (expanded ? c.height() + 8 : 0));
    }

    @Override
    public void doLayout() {
        header.setBounds(0, 0, getWidth(), HEADER);
        content.setBounds(16, HEADER + 4, Math.max(0, getWidth() - 16), Math.max(0, getHeight() - HEADER - 8));
    }

    private final class Header extends Component {
        Header() { setFocusable(true); }

        @Override protected void onMouse(MouseEvent e) {
            if (e.type() == MouseEvent.Type.CLICKED && e.isLeft()) setExpanded(!expanded);
            if (e.type() == MouseEvent.Type.ENTERED || e.type() == MouseEvent.Type.EXITED) repaint();
        }

        @Override protected void onKey(KeyEvent e) {
            if (e.is(Keys.ENTER) || e.is(Keys.SPACE)) { setExpanded(!expanded); e.consume(); }
            else if (e.is(Keys.RIGHT) && !expanded) { setExpanded(true); e.consume(); }
            else if (e.is(Keys.LEFT) && expanded) { setExpanded(false); e.consume(); }
        }

        @Override protected void paint(Graphics g) {
            if (isHovered()) g.color(theme().controlHover()).fillRoundRect(0, 0, getWidth(), getHeight(), Metrics.SMALL_RADIUS);
            (expanded ? Icons.CHEVRON_DOWN : Icons.CHEVRON_RIGHT).paint(g, 4, (getHeight() - 16) / 2, theme().secondaryText());
            Style.text(g, Style.bold(), Style.textColor(this), title, 26, 0, getHeight());
            Style.focusRing(g, this, Metrics.SMALL_RADIUS);
        }
    }
}
