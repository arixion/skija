package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.geom.Size;
import dev.skui.render.Graphics;

/** A thin horizontal or vertical divider line. */
public class Separator extends Component {
    private final Orientation orientation;

    public Separator() { this(Orientation.HORIZONTAL); }

    public Separator(Orientation o) { orientation = o; }

    @Override
    protected Size computePreferredSize() { return orientation == Orientation.HORIZONTAL ? new Size(1, 9) : new Size(9, 1); }

    @Override
    protected void paint(Graphics g) {
        g.color(theme().separator());
        if (orientation == Orientation.HORIZONTAL) g.fillRect(0, (float) Math.floor(getHeight() / 2), getWidth(), 1);
        else g.fillRect((float) Math.floor(getWidth() / 2), 0, 1, getHeight());
    }
}
