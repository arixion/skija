package dev.skui.core.icon;

import dev.skui.render.Graphics;

/** Something paintable at a given size and colour: vector glyphs, images, SVGs. */
public interface Icon {
    float width();

    float height();

    /** Paints with its top-left at (x, y). {@code color} is the current foreground (ignored by full-colour icons). */
    void paint(Graphics g, float x, float y, int color);
}
