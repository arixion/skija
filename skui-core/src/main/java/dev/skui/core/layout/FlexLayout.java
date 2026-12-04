package dev.skui.core.layout;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;

import java.util.List;

/**
 * A row or column with gaps, grow factors and alignment (CSS flexbox-lite). Children use {@link Flex} as
 * layout data to grow; others keep their preferred size along the main axis.
 */
public class FlexLayout implements LayoutManager {
    public enum Direction { ROW, COLUMN }
    public enum Justify { START, CENTER, END, SPACE_BETWEEN }
    public enum Align { START, CENTER, END, STRETCH }

    /** Layout data: {@code grow} shares leftover main-axis space proportionally. */
    public record Flex(float grow) {
        public static final Flex GROW = new Flex(1);
    }

    private final Direction direction;
    private float gap;
    private Justify justify = Justify.START;
    private Align align = Align.STRETCH;

    public FlexLayout(Direction direction) { this(direction, 8); }

    public FlexLayout(Direction direction, float gap) { this.direction = direction; this.gap = gap; }

    public static FlexLayout row(float gap) { return new FlexLayout(Direction.ROW, gap); }

    public static FlexLayout column(float gap) { return new FlexLayout(Direction.COLUMN, gap); }

    public FlexLayout justify(Justify j) { justify = j; return this; }

    public FlexLayout align(Align a) { align = a; return this; }

    public FlexLayout gap(float g) { gap = g; return this; }

    private boolean row() { return direction == Direction.ROW; }

    private static List<Component> visible(Container p) { return p.getComponents().stream().filter(Component::isVisible).toList(); }

    private static float grow(Component c) { return c.getLayoutData() instanceof Flex f ? f.grow() : 0; }

    @Override
    public Size preferredSize(Container p) {
        float main = 0, cross = 0;
        List<Component> cs = visible(p);
        for (Component c : cs) {
            Size s = c.getPreferredSize();
            main += row() ? s.width() : s.height();
            cross = Math.max(cross, row() ? s.height() : s.width());
        }
        main += Math.max(0, cs.size() - 1) * gap;
        Insets in = p.getPadding();
        return row() ? new Size(main + in.horizontal(), cross + in.vertical()) : new Size(cross + in.horizontal(), main + in.vertical());
    }

    @Override
    public Size minimumSize(Container p) {
        float main = 0, cross = 0;
        List<Component> cs = visible(p);
        for (Component c : cs) {
            Size s = grow(c) > 0 ? c.getMinimumSize() : c.getPreferredSize();
            main += row() ? s.width() : s.height();
            cross = Math.max(cross, row() ? s.height() : s.width());
        }
        main += Math.max(0, cs.size() - 1) * gap;
        Insets in = p.getPadding();
        return row() ? new Size(main + in.horizontal(), cross + in.vertical()) : new Size(cross + in.horizontal(), main + in.vertical());
    }

    /** Main-axis sizes of {@code cs} within {@code mainSize}: preferred, plus grow / minus shrink. */
    private float[] mainSizes(List<Component> cs, float mainSize, float crossForColumn) {
        float[] sizes = new float[cs.size()];
        float used = 0, totalGrow = 0;
        for (int i = 0; i < cs.size(); i++) {
            Component c = cs.get(i);
            sizes[i] = row() ? c.getPreferredSize().width() : c.heightForWidth(childCross(c, crossForColumn));
            used += sizes[i];
            totalGrow += grow(c);
        }
        used += (cs.size() - 1) * gap;
        float free = mainSize - used;
        if (free > 0 && totalGrow > 0) {
            for (int i = 0; i < cs.size(); i++) sizes[i] += free * grow(cs.get(i)) / totalGrow;
        } else if (free < 0) {
            float shrinkable = 0;
            for (int i = 0; i < cs.size(); i++) if (grow(cs.get(i)) > 0) {
                Size m = cs.get(i).getMinimumSize();
                shrinkable += Math.max(0, sizes[i] - (row() ? m.width() : m.height()));
            }
            if (shrinkable > 0) {
                float take = Math.min(-free, shrinkable);
                for (int i = 0; i < cs.size(); i++) if (grow(cs.get(i)) > 0) {
                    Size m = cs.get(i).getMinimumSize();
                    float room = Math.max(0, sizes[i] - (row() ? m.width() : m.height()));
                    sizes[i] -= take * room / shrinkable;
                }
            }
        }
        return sizes;
    }

    /** Width a column child gets: the full cross size when stretched, else its preferred width (clamped). */
    private float childCross(Component c, float cross) {
        return align == Align.STRETCH ? cross : Math.min(c.getPreferredSize().width(), cross);
    }

    @Override
    public float heightForWidth(Container p, float width) {
        List<Component> cs = visible(p);
        Insets in = p.getPadding();
        float inner = Math.max(0, width - in.horizontal());
        if (cs.isEmpty()) return in.vertical();
        if (!row()) {
            float h = 0;
            for (Component c : cs) h += c.heightForWidth(childCross(c, inner));
            return h + (cs.size() - 1) * gap + in.vertical();
        }
        float[] sizes = mainSizes(cs, inner, 0);
        float h = 0;
        for (int i = 0; i < cs.size(); i++) h = Math.max(h, cs.get(i).heightForWidth(Math.max(0, sizes[i])));
        return h + in.vertical();
    }

    @Override
    public void layout(Container p) {
        List<Component> cs = visible(p);
        if (cs.isEmpty()) return;
        Insets in = p.getPadding();
        float mainSize = row() ? p.getWidth() - in.horizontal() : p.getHeight() - in.vertical();
        float crossSize = row() ? p.getHeight() - in.vertical() : p.getWidth() - in.horizontal();
        float[] sizes = mainSizes(cs, mainSize, crossSize);
        float used = (cs.size() - 1) * gap;
        for (float v : sizes) used += v;
        float free = mainSize - used;

        float pos = row() ? in.left() : in.top();
        float spacing = gap;
        if (free > 0.5f) {
            switch (justify) {
                case CENTER -> pos += free / 2;
                case END -> pos += free;
                case SPACE_BETWEEN -> { if (cs.size() > 1) spacing += free / (cs.size() - 1); }
                default -> {}
            }
        }
        float crossStart = row() ? in.top() : in.left();
        for (int i = 0; i < cs.size(); i++) {
            Component c = cs.get(i);
            float m = Math.max(0, sizes[i]);
            float pc = row() ? c.heightForWidth(m) : c.getPreferredSize().width();
            float cSize = align == Align.STRETCH ? crossSize : Math.min(pc, crossSize);
            float cPos = switch (align) {
                case START, STRETCH -> crossStart;
                case CENTER -> crossStart + (crossSize - cSize) / 2;
                case END -> crossStart + crossSize - cSize;
            };
            if (row()) c.setBounds(pos, cPos, m, cSize); else c.setBounds(cPos, pos, cSize, m);
            pos += m + spacing;
        }
    }
}
