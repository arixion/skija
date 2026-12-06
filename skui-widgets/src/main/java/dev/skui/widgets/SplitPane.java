package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Size;
import dev.skui.platform.CursorShape;
import dev.skui.render.Graphics;

/** Two components separated by a draggable divider. */
public class SplitPane extends Container {
    private static final float DIVIDER = 6;
    private final Orientation orientation;
    private Component first, second;
    private float ratio = 0.5f;
    private float firstMin = 60, secondMin = 60;
    private float fixed = -1; // divider position in px once the user dragged it
    private final Divider divider = new Divider();

    /** HORIZONTAL = side by side; VERTICAL = stacked. */
    public SplitPane(Orientation o, Component first, Component second) {
        this.orientation = o;
        divider.setCursor(horiz() ? CursorShape.RESIZE_COL : CursorShape.RESIZE_ROW); // not in Divider(): orientation is unset while fields initialise
        add(divider);
        setFirst(first);
        setSecond(second);
    }

    public void setFirst(Component c) { if (first != null) remove(first); first = c; if (c != null) add(c, null, 0); }

    public void setSecond(Component c) { if (second != null) remove(second); second = c; if (c != null) add(c, null, 0); }

    /** Initial share of the first component (0..1). */
    public SplitPane ratio(float r) { ratio = r; fixed = -1; revalidate(); return this; }

    public SplitPane minimums(float a, float b) { firstMin = a; secondMin = b; revalidate(); return this; }

    public float getDividerLocation() { return pos(); }

    public void setDividerLocation(float px) { fixed = px; revalidate(); }

    private boolean horiz() { return orientation == Orientation.HORIZONTAL; }

    private float total() { return (horiz() ? getWidth() : getHeight()) - DIVIDER; }

    private float pos() {
        float p = fixed >= 0 ? fixed : total() * ratio;
        return Math.max(Math.min(firstMin, total()), Math.min(p, total() - secondMin));
    }

    @Override
    protected Size computePreferredSize() {
        Size a = first != null ? first.getPreferredSize() : Size.ZERO, b = second != null ? second.getPreferredSize() : Size.ZERO;
        return horiz() ? new Size(a.width() + b.width() + DIVIDER, Math.max(a.height(), b.height()))
                : new Size(Math.max(a.width(), b.width()), a.height() + b.height() + DIVIDER);
    }

    @Override
    public void doLayout() {
        float p = Math.max(0, pos()), w = getWidth(), h = getHeight();
        if (horiz()) {
            if (first != null) first.setBounds(0, 0, p, h);
            divider.setBounds(p, 0, DIVIDER, h);
            if (second != null) second.setBounds(p + DIVIDER, 0, Math.max(0, w - p - DIVIDER), h);
        } else {
            if (first != null) first.setBounds(0, 0, w, p);
            divider.setBounds(0, p, w, DIVIDER);
            if (second != null) second.setBounds(0, p + DIVIDER, w, Math.max(0, h - p - DIVIDER));
        }
    }

    private final class Divider extends Component {
        private float grab;

        @Override
        protected void onMouse(MouseEvent e) {
            float p = horiz() ? e.rootX() - SplitPane.this.rootX() : e.rootY() - SplitPane.this.rootY();
            switch (e.type()) {
                case PRESSED -> grab = p - pos();
                case DRAGGED -> setDividerLocation(Math.max(firstMin, Math.min(total() - secondMin, p - grab)));
                case ENTERED, EXITED -> repaint();
                default -> {}
            }
        }

        @Override
        protected void paint(Graphics g) {
            g.color(isHovered() || isPressed() ? theme().accent() : theme().separator());
            if (horiz()) g.fillRect(getWidth() / 2 - 0.5f, 0, isHovered() || isPressed() ? 2 : 1, getHeight());
            else g.fillRect(0, getHeight() / 2 - 0.5f, getWidth(), isHovered() || isPressed() ? 2 : 1);
        }
    }
}
