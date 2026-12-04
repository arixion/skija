package dev.skui.core.layout;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;

import java.util.ArrayList;
import java.util.List;

/**
 * Swing's GridBagLayout: children occupy cells (with spans), columns and rows take their content's preferred
 * size, and extra space goes to columns/rows by weight. Children use {@link Constraints} as layout data.
 */
public final class GridBagLayout implements LayoutManager {

    public enum Fill { NONE, HORIZONTAL, VERTICAL, BOTH }

    public enum Anchor { CENTER, NORTH, NORTHEAST, EAST, SOUTHEAST, SOUTH, SOUTHWEST, WEST, NORTHWEST }

    /** Per-child constraints; build fluently: {@code new Constraints(0, 1).span(2, 1).weight(1, 0).fill(HORIZONTAL)}. */
    public static final class Constraints {
        public int gridx, gridy, gridwidth = 1, gridheight = 1;
        public float weightx, weighty;
        public Fill fill = Fill.NONE;
        public Anchor anchor = Anchor.WEST;
        public Insets insets = Insets.of(4);

        public Constraints(int gridx, int gridy) { this.gridx = gridx; this.gridy = gridy; }

        public Constraints span(int w, int h) { gridwidth = w; gridheight = h; return this; }
        public Constraints weight(float wx, float wy) { weightx = wx; weighty = wy; return this; }
        public Constraints fill(Fill f) { fill = f; return this; }
        public Constraints anchor(Anchor a) { anchor = a; return this; }
        public Constraints insets(Insets i) { insets = i; return this; }
    }

    private record Cell(Component c, Constraints k, Size pref) {}

    private static List<Cell> cells(Container p) {
        List<Cell> out = new ArrayList<>();
        for (Component c : p.getComponents()) {
            if (!c.isVisible()) continue;
            Constraints k = c.getLayoutData() instanceof Constraints cc ? cc : new Constraints(0, out.size());
            out.add(new Cell(c, k, c.getPreferredSize()));
        }
        return out;
    }

    private record Grid(float[] colW, float[] rowH, float[] colWeight, float[] rowWeight) {}

    private static Grid measure(List<Cell> cells) {
        int nc = 0, nr = 0;
        for (Cell c : cells) { nc = Math.max(nc, c.k.gridx + c.k.gridwidth); nr = Math.max(nr, c.k.gridy + c.k.gridheight); }
        float[] colW = new float[nc], rowH = new float[nr], colWt = new float[nc], rowWt = new float[nr];
        // single-span cells first, then distribute spanning cells' excess evenly
        for (int pass = 0; pass < 2; pass++) {
            for (Cell c : cells) {
                float w = c.pref.width() + c.k.insets.horizontal(), h = c.pref.height() + c.k.insets.vertical();
                boolean singleW = c.k.gridwidth == 1, singleH = c.k.gridheight == 1;
                if ((pass == 0) == singleW) {
                    float have = 0;
                    for (int i = 0; i < c.k.gridwidth; i++) have += colW[c.k.gridx + i];
                    if (w > have) for (int i = 0; i < c.k.gridwidth; i++) colW[c.k.gridx + i] += (w - have) / c.k.gridwidth;
                }
                if ((pass == 0) == singleH) {
                    float have = 0;
                    for (int i = 0; i < c.k.gridheight; i++) have += rowH[c.k.gridy + i];
                    if (h > have) for (int i = 0; i < c.k.gridheight; i++) rowH[c.k.gridy + i] += (h - have) / c.k.gridheight;
                }
            }
        }
        for (Cell c : cells) {
            int lastCol = c.k.gridx + c.k.gridwidth - 1, lastRow = c.k.gridy + c.k.gridheight - 1;
            colWt[lastCol] = Math.max(colWt[lastCol], c.k.weightx);
            rowWt[lastRow] = Math.max(rowWt[lastRow], c.k.weighty);
        }
        return new Grid(colW, rowH, colWt, rowWt);
    }

    private static float sum(float[] a) { float s = 0; for (float v : a) s += v; return s; }

    @Override
    public Size preferredSize(Container p) {
        Grid g = measure(cells(p));
        Insets in = p.getPadding();
        return new Size(sum(g.colW) + in.horizontal(), sum(g.rowH) + in.vertical());
    }

    @Override
    public void layout(Container p) {
        List<Cell> cells = cells(p);
        if (cells.isEmpty()) return;
        Grid g = measure(cells);
        Insets in = p.getPadding();
        distribute(g.colW, g.colWeight, p.getWidth() - in.horizontal());
        distribute(g.rowH, g.rowWeight, p.getHeight() - in.vertical());
        float[] colX = new float[g.colW.length + 1], rowY = new float[g.rowH.length + 1];
        colX[0] = in.left();
        for (int i = 0; i < g.colW.length; i++) colX[i + 1] = colX[i] + g.colW[i];
        rowY[0] = in.top();
        for (int i = 0; i < g.rowH.length; i++) rowY[i + 1] = rowY[i] + g.rowH[i];

        for (Cell c : cells) {
            Constraints k = c.k;
            float cx = colX[k.gridx] + k.insets.left(), cy = rowY[k.gridy] + k.insets.top();
            float cw = colX[k.gridx + k.gridwidth] - colX[k.gridx] - k.insets.horizontal();
            float ch = rowY[k.gridy + k.gridheight] - rowY[k.gridy] - k.insets.vertical();
            float w = (k.fill == Fill.HORIZONTAL || k.fill == Fill.BOTH) ? cw : Math.min(cw, c.pref.width());
            float h = (k.fill == Fill.VERTICAL || k.fill == Fill.BOTH) ? ch : Math.min(ch, c.pref.height());
            float x = switch (k.anchor) {
                case WEST, NORTHWEST, SOUTHWEST -> cx;
                case EAST, NORTHEAST, SOUTHEAST -> cx + cw - w;
                default -> cx + (cw - w) / 2;
            };
            float y = switch (k.anchor) {
                case NORTH, NORTHWEST, NORTHEAST -> cy;
                case SOUTH, SOUTHWEST, SOUTHEAST -> cy + ch - h;
                default -> cy + (ch - h) / 2;
            };
            c.c.setBounds(x, y, Math.max(0, w), Math.max(0, h));
        }
    }

    /** Adds (or removes) space so sizes total {@code avail}: by weight, or evenly at the end if all weights are 0. */
    private static void distribute(float[] sizes, float[] weights, float avail) {
        float extra = avail - sum(sizes);
        if (Math.abs(extra) < 0.01f || sizes.length == 0) return;
        float tw = sum(weights);
        if (tw <= 0) {
            if (extra < 0) for (int i = 0; i < sizes.length; i++) sizes[i] = Math.max(0, sizes[i] + extra / sizes.length);
            return; // like Swing: unweighted grids stay at preferred size, centred by the caller's padding
        }
        for (int i = 0; i < sizes.length; i++) sizes[i] = Math.max(0, sizes[i] + extra * weights[i] / tw);
    }
}
