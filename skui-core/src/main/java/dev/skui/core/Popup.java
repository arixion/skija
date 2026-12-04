package dev.skui.core;

import dev.skui.core.geom.Rect;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Metrics;

/**
 * A floating component above the window content: menus, dropdowns, tooltips, date pickers. Popups are drawn
 * inside the window (lightweight, like Swing's), with a shadow and rounded corners.
 */
public final class Popup {
    /** Where to put a popup relative to its anchor rectangle. */
    public enum Placement { BELOW, ABOVE, RIGHT, AT_POINT }

    final Component content;
    final Component owner;
    boolean autoClose = true;
    boolean interactive = true;
    boolean shadow = true;
    boolean modal;
    Component keyTarget;
    Runnable onClose;
    RootPane root;
    java.util.function.BiFunction<Size, Size, Rect> positioner;

    Popup(Component content, Component owner) {
        this.content = content;
        this.owner = owner;
    }

    public Component content() { return content; }
    public Component owner() { return owner; }

    /** Closes when the user clicks outside it or presses Escape (default true). */
    public Popup autoClose(boolean b) { autoClose = b; return this; }

    /** Receives no pointer input (tooltips). */
    public Popup interactive(boolean b) { interactive = b; return this; }

    public Popup shadow(boolean b) { shadow = b; return this; }

    /**
     * While open, everything behind it (the window and earlier popups) is drawn blurred and takes no clicks,
     * scrolling or drops. Combine with {@code autoClose(false)} for a dialog that only its own buttons close.
     */
    public Popup modal(boolean b) { modal = b; if (root != null) root.repaint(); return this; }

    /** Component that gets keyboard events first while this popup is open (e.g. the menu, the dropdown list). */
    public Popup keyTarget(Component c) { keyTarget = c; return this; }

    public Popup onClose(Runnable r) { onClose = r; return this; }

    /**
     * Places the popup every frame from (root size, content preferred size) instead of keeping its initial
     * position; for things pinned to a corner of the window, such as notification toasts.
     */
    public Popup positioner(java.util.function.BiFunction<Size, Size, Rect> f) { positioner = f; return this; }

    /** The current close callback, so callers can chain onto it. */
    public Runnable onCloseAction() { return onClose; }

    public boolean isOpen() { return root != null; }

    public void close() { if (root != null) root.closePopup(this); }

    static float radius() { return Metrics.RADIUS; }

    Rect bounds() { return content.getBounds(); }
}
