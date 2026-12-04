package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.geom.Size;
import dev.skui.render.Graphics;

/** Divider line between menu groups. */
public class MenuSeparator extends Component {
    @Override protected Size computePreferredSize() { return new Size(20, 9); }

    @Override protected void paint(Graphics g) {
        g.color(theme().separator()).fillRect(10, (float) Math.floor(getHeight() / 2), getWidth() - 20, 1);
    }
}
