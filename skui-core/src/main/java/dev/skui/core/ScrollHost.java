package dev.skui.core;

import dev.skui.core.geom.Rect;

/** A container that can scroll a descendant's rectangle into view (implemented by scroll panes). */
public interface ScrollHost {
    /** {@code rect} is in {@code target}'s local coordinates. */
    void scrollToVisible(Component target, Rect rect);
}
