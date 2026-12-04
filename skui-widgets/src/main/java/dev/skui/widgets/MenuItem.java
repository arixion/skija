package dev.skui.widgets;

import dev.skui.core.event.KeyStroke;
import dev.skui.core.icon.Icon;

/** A clickable menu command with optional icon and keyboard accelerator. */
public class MenuItem extends MenuElement {
    private Runnable action;

    public MenuItem(String text) { this(text, null, null); }

    public MenuItem(String text, Runnable action) { this(text, null, action); }

    public MenuItem(String text, Icon icon, Runnable action) {
        super(text, icon);
        this.action = action;
    }

    public void setAction(Runnable r) { action = r; }

    /** e.g. {@code "Ctrl+S"}. Registered window-wide when the item belongs to a {@link MenuBar}. */
    public MenuItem accelerator(String ks) { accelerator = KeyStroke.parse(ks); revalidate(); return this; }

    public MenuItem accelerator(KeyStroke ks) { accelerator = ks; revalidate(); return this; }

    @Override
    void activate() {
        MenuPanel p = panel();
        if (p != null) p.closeAll();
        perform();
    }

    /** Runs the action without touching popups (used by accelerators). */
    void perform() {
        if (action != null && isEnabled()) action.run();
    }
}
