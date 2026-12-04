package dev.skui.core;

import dev.skui.core.window.FrameWindow;

/**
 * A secondary window attached to an owner. A modal dialog blocks input to its owner until it closes; there is
 * no nested event loop, so results come back through callbacks (see {@code OptionPane}).
 */
public class Dialog extends Window {
    private final Window owner;
    private final boolean modal;

    public Dialog(Window owner, String title, boolean modal) {
        super(title);
        this.owner = owner;
        this.modal = modal;
    }

    /** The window that owns the dialog containing {@code c}, or null. */
    public static Window windowOf(Component c) {
        RootPane r = c.getRootPane();
        return r != null && r.host() instanceof Window w ? w : null;
    }

    public Window getOwner() { return owner; }

    @Override
    public dev.skui.core.theme.Theme theme() {
        return pinnedTheme == null && owner != null ? owner.theme() : super.theme();
    }

    public boolean isModal() { return modal; }

    @Override
    protected void onShow(FrameWindow fw) {
        if (owner != null) {
            owner.owned.add(this);
            if (owner.pinnedTheme != null && pinnedTheme == null) fw.setTheme(owner.pinnedTheme);
            if (owner.frameWindow() != null) fw.nativeWindow().setParent(owner.frameWindow().nativeWindow());
            if (modal) owner.root.setBlocked(true);
        }
        bindKey("Escape", this::requestClose);
    }

    @Override
    protected void onClose() {
        if (owner != null) {
            owner.owned.remove(this);
            if (modal) {
                boolean stillBlocked = false;
                for (Window w : owner.owned) stillBlocked |= w instanceof Dialog d && d.modal;
                owner.root.setBlocked(stillBlocked);
                owner.root.repaint();
            }
        }
    }
}
