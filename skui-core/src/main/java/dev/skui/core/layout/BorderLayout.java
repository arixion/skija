package dev.skui.core.layout;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;

/** Swing's BorderLayout: NORTH/SOUTH span the width, WEST/EAST fill the middle band, CENTER takes the rest. */
public final class BorderLayout implements LayoutManager {
    public static final String NORTH = "North", SOUTH = "South", EAST = "East", WEST = "West", CENTER = "Center";

    private final float hgap, vgap;

    public BorderLayout() { this(0, 0); }

    public BorderLayout(float hgap, float vgap) { this.hgap = hgap; this.vgap = vgap; }

    private static Component find(Container p, String where) {
        for (Component c : p.getComponents()) {
            if (!c.isVisible()) continue;
            Object d = c.getLayoutData();
            if (where.equals(d) || (d == null && where.equals(CENTER))) return c;
        }
        return null;
    }

    @Override
    public Size preferredSize(Container p) {
        Component n = find(p, NORTH), s = find(p, SOUTH), e = find(p, EAST), w = find(p, WEST), c = find(p, CENTER);
        float midW = 0, midH = 0;
        if (w != null) { Size z = w.getPreferredSize(); midW += z.width() + hgap; midH = Math.max(midH, z.height()); }
        if (e != null) { Size z = e.getPreferredSize(); midW += z.width() + hgap; midH = Math.max(midH, z.height()); }
        if (c != null) { Size z = c.getPreferredSize(); midW += z.width(); midH = Math.max(midH, z.height()); }
        float width = midW, height = midH;
        if (n != null) { Size z = n.getPreferredSize(); width = Math.max(width, z.width()); height += z.height() + vgap; }
        if (s != null) { Size z = s.getPreferredSize(); width = Math.max(width, z.width()); height += z.height() + vgap; }
        Insets in = p.getPadding();
        return new Size(width + in.horizontal(), height + in.vertical());
    }

    @Override
    public float heightForWidth(Container p, float width) {
        Insets in = p.getPadding();
        float inner = Math.max(0, width - in.horizontal());
        Component n = find(p, NORTH), s = find(p, SOUTH), e = find(p, EAST), w = find(p, WEST), c = find(p, CENTER);
        float h = 0;
        if (n != null) h += n.heightForWidth(inner) + vgap;
        if (s != null) h += s.heightForWidth(inner) + vgap;
        float mid = 0, cw = inner;
        if (w != null) { float ww = w.getPreferredSize().width(); cw -= ww + hgap; mid = Math.max(mid, w.heightForWidth(ww)); }
        if (e != null) { float ew = e.getPreferredSize().width(); cw -= ew + hgap; mid = Math.max(mid, e.heightForWidth(ew)); }
        if (c != null) mid = Math.max(mid, c.heightForWidth(Math.max(0, cw)));
        return h + mid + in.vertical();
    }

    @Override
    public void layout(Container p) {
        Insets in = p.getPadding();
        float top = in.top(), bottom = p.getHeight() - in.bottom(), left = in.left(), right = p.getWidth() - in.right();
        Component n = find(p, NORTH), s = find(p, SOUTH), e = find(p, EAST), w = find(p, WEST), c = find(p, CENTER);
        if (n != null) { float h = n.heightForWidth(right - left); n.setBounds(left, top, right - left, h); top += h + vgap; }
        if (s != null) { float h = s.heightForWidth(right - left); s.setBounds(left, bottom - h, right - left, h); bottom -= h + vgap; }
        if (e != null) { float wd = e.getPreferredSize().width(); e.setBounds(right - wd, top, wd, Math.max(0, bottom - top)); right -= wd + hgap; }
        if (w != null) { float wd = w.getPreferredSize().width(); w.setBounds(left, top, wd, Math.max(0, bottom - top)); left += wd + hgap; }
        if (c != null) c.setBounds(left, top, Math.max(0, right - left), Math.max(0, bottom - top));
    }
}
