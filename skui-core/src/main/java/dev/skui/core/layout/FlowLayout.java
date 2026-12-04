package dev.skui.core.layout;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;

import java.util.ArrayList;
import java.util.List;

/** Lays children out left to right at their preferred size, wrapping to new rows; rows are vertically centred. */
public final class FlowLayout implements LayoutManager {
    public enum Align { LEFT, CENTER, RIGHT }

    private final Align align;
    private final float hgap, vgap;

    public FlowLayout() { this(Align.LEFT, 8, 8); }

    public FlowLayout(Align align) { this(align, 8, 8); }

    public FlowLayout(Align align, float hgap, float vgap) { this.align = align; this.hgap = hgap; this.vgap = vgap; }

    @Override
    public Size preferredSize(Container p) {
        float w = 0, h = 0;
        boolean first = true;
        for (Component c : p.getComponents()) {
            if (!c.isVisible()) continue;
            Size s = c.getPreferredSize();
            w += (first ? 0 : hgap) + s.width();
            h = Math.max(h, s.height());
            first = false;
        }
        Insets in = p.getPadding();
        return new Size(w + in.horizontal(), h + in.vertical());
    }

    @Override
    public void layout(Container p) {
        Insets in = p.getPadding();
        float maxW = p.getWidth() - in.horizontal();
        List<Component> row = new ArrayList<>();
        float rowW = 0, rowH = 0, y = in.top();
        for (Component c : p.getComponents()) {
            if (!c.isVisible()) continue;
            Size s = c.getPreferredSize();
            float add = (row.isEmpty() ? 0 : hgap) + s.width();
            if (!row.isEmpty() && rowW + add > maxW) {
                place(row, rowW, rowH, y, in.left(), maxW);
                y += rowH + vgap;
                row.clear();
                rowW = rowH = 0;
                add = s.width();
            }
            row.add(c);
            rowW += add;
            rowH = Math.max(rowH, s.height());
        }
        if (!row.isEmpty()) place(row, rowW, rowH, y, in.left(), maxW);
    }

    private void place(List<Component> row, float rowW, float rowH, float y, float left, float maxW) {
        float x = switch (align) {
            case LEFT -> left;
            case CENTER -> left + (maxW - rowW) / 2;
            case RIGHT -> left + maxW - rowW;
        };
        for (Component c : row) {
            Size s = c.getPreferredSize();
            c.setBounds(x, y + (rowH - s.height()) / 2, s.width(), s.height());
            x += s.width() + hgap;
        }
    }
}
