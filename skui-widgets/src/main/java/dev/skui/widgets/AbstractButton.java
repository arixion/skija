package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.icon.Icon;
import dev.skui.platform.Keys;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Common behaviour of clickable controls: text, icon, selection state, action listeners, Space/Enter activation. */
public abstract class AbstractButton extends Component {
    private String text;
    private Icon icon;
    private boolean selected;
    private final List<Runnable> actions = new ArrayList<>();
    private final List<Consumer<Boolean>> changeListeners = new ArrayList<>();
    ButtonGroup group;
    boolean keyPressed;

    protected AbstractButton(String text, Icon icon) {
        this.text = text == null ? "" : text;
        this.icon = icon;
        setFocusable(true);
    }

    public String getText() { return text; }
    public void setText(String t) { text = t == null ? "" : t; revalidate(); repaint(); }

    public Icon getIcon() { return icon; }
    public void setIcon(Icon i) { icon = i; revalidate(); repaint(); }

    public boolean isSelected() { return selected; }

    public void setSelected(boolean s) {
        if (selected == s) return;
        selected = s;
        if (s && group != null) group.selected(this);
        for (Consumer<Boolean> l : List.copyOf(changeListeners)) l.accept(s);
        repaint();
    }

    /** Runs when the button is activated (click, Space or Enter). */
    public void onAction(Runnable r) { if (r != null) actions.add(r); }

    /** Runs when the selected state changes (toggles, checkboxes, radios). */
    public void onChange(Consumer<Boolean> l) { changeListeners.add(l); }

    /** Programmatic click. */
    public void click() {
        if (!isEnabledInHierarchy()) return;
        toggle();
        for (Runnable r : List.copyOf(actions)) r.run();
    }

    /** Selection change applied on click; plain buttons do nothing. */
    protected void toggle() {}

    /** Shown as pressed: mouse held inside, or Space held. */
    protected boolean isArmed() { return keyPressed || (isPressed() && isHovered()); }

    @Override
    protected void onMouse(MouseEvent e) {
        if (e.type() == MouseEvent.Type.CLICKED && e.isLeft()) click();
        if (e.type() == MouseEvent.Type.ENTERED || e.type() == MouseEvent.Type.EXITED) repaint();
    }

    @Override
    protected void onKey(KeyEvent e) {
        if (e.key() == Keys.SPACE && e.mods() == 0) {
            if (e.type() == KeyEvent.Type.PRESSED) { if (!e.isRepeat()) { keyPressed = true; repaint(); } e.consume(); }
            else if (e.type() == KeyEvent.Type.RELEASED && keyPressed) { keyPressed = false; repaint(); click(); e.consume(); }
        } else if (e.is(Keys.ENTER) && activatesOnEnter()) {
            click();
            e.consume();
        }
    }

    protected boolean activatesOnEnter() { return true; }

    @Override
    protected void onFocusChanged(boolean focused) { if (!focused) keyPressed = false; }
}
