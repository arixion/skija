package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.Spacer;
import dev.skui.core.geom.Insets;
import dev.skui.core.icon.Icon;
import dev.skui.core.layout.FlexLayout;
import dev.skui.render.Graphics;

/** A row of flat tool buttons and other controls. */
public class ToolBar extends Container {
    public ToolBar() {
        super(FlexLayout.row(2).align(FlexLayout.Align.CENTER));
        setPadding(new Insets(3, 6, 3, 6));
    }

    public Button addButton(Icon icon, String tooltip, Runnable action) { return add(Button.flat(icon, tooltip, action)); }

    public ToggleButton addToggle(Icon icon, String tooltip) {
        ToggleButton b = new ToggleButton(icon);
        b.kind(Button.Kind.FLAT);
        b.setTooltip(tooltip);
        return add(b);
    }

    public void addSeparator() {
        Separator s = new Separator(Orientation.VERTICAL);
        s.setPreferredSize(9, 20);
        add(s);
    }

    /** Pushes the following items to the right edge. */
    public void addGlue() { add(Spacer.glue()); }

    @Override
    public <T extends Component> T add(T c) {
        if (c instanceof Button b && !(c instanceof ComboBox<?>) && b.kind() == Button.Kind.DEFAULT) b.kind(Button.Kind.FLAT);
        return super.add(c);
    }

    @Override
    protected void paint(Graphics g) {
        g.color(theme().separator()).fillRect(0, getHeight() - 1, getWidth(), 1);
    }
}
