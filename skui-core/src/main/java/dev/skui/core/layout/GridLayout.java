package dev.skui.core.layout;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;

import java.util.List;

/** Equal-sized cells in a fixed grid. Use 0 rows (or 0 columns) to grow in that direction. */
public final class GridLayout implements LayoutManager {
    private final int rows, cols;
    private final float hgap, vgap;

    public GridLayout(int rows, int cols) { this(rows, cols, 8, 8); }

    public GridLayout(int rows, int cols, float hgap, float vgap) {
        if (rows <= 0 && cols <= 0) throw new IllegalArgumentException("rows or cols must be > 0");
        this.rows = rows;
        this.cols = cols;
        this.hgap = hgap;
        this.vgap = vgap;
    }

    private int[] dims(int n) {
        int c = cols > 0 ? cols : (n + rows - 1) / Math.max(1, rows);
        int r = rows > 0 ? rows : (n + c - 1) / Math.max(1, c);
        if (rows > 0 && cols > 0) { r = rows; c = cols; }
        return new int[]{Math.max(1, r), Math.max(1, c)};
    }

    private static List<Component> visible(Container p) { return p.getComponents().stream().filter(Component::isVisible).toList(); }

    @Override
    public Size preferredSize(Container p) {
        List<Component> cs = visible(p);
        int[] d = dims(cs.size());
        float cw = 0, ch = 0;
        for (Component c : cs) { Size s = c.getPreferredSize(); cw = Math.max(cw, s.width()); ch = Math.max(ch, s.height()); }
        Insets in = p.getPadding();
        return new Size(d[1] * cw + (d[1] - 1) * hgap + in.horizontal(), d[0] * ch + (d[0] - 1) * vgap + in.vertical());
    }

    @Override
    public void layout(Container p) {
        List<Component> cs = visible(p);
        int[] d = dims(cs.size());
        Insets in = p.getPadding();
        float cw = (p.getWidth() - in.horizontal() - (d[1] - 1) * hgap) / d[1];
        float ch = (p.getHeight() - in.vertical() - (d[0] - 1) * vgap) / d[0];
        for (int i = 0; i < cs.size(); i++) {
            int r = i / d[1], c = i % d[1];
            cs.get(i).setBounds(in.left() + c * (cw + hgap), in.top() + r * (ch + vgap), Math.max(0, cw), Math.max(0, ch));
        }
    }
}
