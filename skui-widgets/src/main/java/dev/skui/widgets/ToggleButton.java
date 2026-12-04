package dev.skui.widgets;

import dev.skui.core.icon.Icon;

/** A button that stays pressed while selected. */
public class ToggleButton extends Button {
    public ToggleButton(String text) { super(text); }

    public ToggleButton(Icon icon) { super(icon); }

    public ToggleButton(String text, Icon icon) { super(text, icon); }

    @Override
    protected void toggle() {
        if (group != null && isSelected()) return;
        setSelected(!isSelected());
    }

    @Override
    protected boolean isArmed() { return super.isArmed() || isSelected(); }
}
