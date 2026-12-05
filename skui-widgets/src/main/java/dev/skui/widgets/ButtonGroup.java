package dev.skui.widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Mutually exclusive selection for radio buttons, toggle buttons and radio menu items. */
public final class ButtonGroup {
    private final List<AbstractButton> buttons = new ArrayList<>();
    private final List<Consumer<AbstractButton>> listeners = new ArrayList<>();
    private AbstractButton selected;

    public ButtonGroup(AbstractButton... bs) { for (AbstractButton b : bs) add(b); }

    public <T extends AbstractButton> T add(T b) {
        buttons.add(b);
        b.group = this;
        if (b.isSelected()) selected(b);
        return b;
    }

    public List<AbstractButton> buttons() { return List.copyOf(buttons); }

    public AbstractButton getSelection() { return selected; }

    public void onSelectionChanged(Consumer<AbstractButton> l) { listeners.add(l); }

    void selected(AbstractButton b) {
        if (selected == b) return;
        AbstractButton old = selected;
        selected = b;
        if (old != null) old.setSelected(false);
        for (Consumer<AbstractButton> l : List.copyOf(listeners)) l.accept(b);
    }

    /** Moves the selection to the next/previous enabled button (arrow keys in a radio group). */
    void step(AbstractButton from, int dir) {
        int i = buttons.indexOf(from);
        for (int k = 1; k <= buttons.size(); k++) {
            AbstractButton b = buttons.get(Math.floorMod(i + dir * k, buttons.size()));
            if (b.isEnabledInHierarchy() && b.isShowing()) {
                b.requestFocus(true);
                b.click();
                return;
            }
        }
    }
}
