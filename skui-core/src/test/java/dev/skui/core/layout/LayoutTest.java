package dev.skui.core.layout;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.Spacer;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LayoutTest {
    static Component box(float w, float h) { return new Spacer(w, h); }

    static Container laidOut(Container c, float w, float h) {
        c.setBounds(0, 0, w, h);
        c.validate();
        return c;
    }

    @Test
    void flexRowDistributesFreeSpaceByGrow() {
        Container c = new Container(FlexLayout.row(10));
        Component a = c.add(box(50, 20));
        Component b = c.add(box(0, 20), new FlexLayout.Flex(1));
        Component d = c.add(box(0, 20), new FlexLayout.Flex(3));
        assertEquals(new Size(70, 20), c.getPreferredSize());
        laidOut(c, 290, 30);
        assertEquals(50, a.getWidth());
        assertEquals(55, b.getWidth());
        assertEquals(165, d.getWidth());
        assertEquals(125, d.getX());
        assertEquals(30, d.getHeight(), "STRETCH fills the cross axis");
    }

    @Test
    void flexJustifyEndAndPadding() {
        Container c = new Container(FlexLayout.row(0).justify(FlexLayout.Justify.END));
        c.setPadding(Insets.of(5));
        Component a = c.add(box(40, 10));
        laidOut(c, 200, 20);
        assertEquals(155, a.getX());
        assertEquals(5, a.getY());
    }

    @Test
    void borderLayoutRegions() {
        Container c = new Container(new BorderLayout());
        Component n = c.add(box(10, 20), BorderLayout.NORTH);
        Component s = c.add(box(10, 30), BorderLayout.SOUTH);
        Component w = c.add(box(40, 10), BorderLayout.WEST);
        Component e = c.add(box(60, 10), BorderLayout.EAST);
        Component center = c.add(box(100, 100));
        assertEquals(new Size(200, 150), c.getPreferredSize());
        laidOut(c, 400, 300);
        assertEquals(400, n.getWidth());
        assertEquals(270, s.getY());
        assertEquals(250, w.getHeight());
        assertEquals(340, e.getX());
        assertEquals(40, center.getX());
        assertEquals(300, center.getWidth());
        assertEquals(250, center.getHeight());
    }

    @Test
    void gridLayoutEqualCells() {
        Container c = new Container(new GridLayout(2, 2, 10, 10));
        Component[] cs = new Component[4];
        for (int i = 0; i < 4; i++) cs[i] = c.add(box(10, 10));
        laidOut(c, 210, 110);
        assertEquals(100, cs[3].getWidth());
        assertEquals(110, cs[3].getX());
        assertEquals(60, cs[3].getY());
    }

    @Test
    void flowLayoutWraps() {
        Container c = new Container(new FlowLayout(FlowLayout.Align.LEFT, 5, 5));
        Component a = c.add(box(60, 20)), b = c.add(box(60, 20)), d = c.add(box(60, 20));
        laidOut(c, 130, 100);
        assertEquals(65, b.getX());
        assertEquals(0, d.getX());
        assertEquals(25, d.getY());
        assertEquals(0, a.getY());
    }

    @Test
    void gridBagWeightsAndSpans() {
        Container c = new Container(new GridBagLayout());
        Insets ins = Insets.ZERO;
        Component label = c.add(box(50, 20), new GridBagLayout.Constraints(0, 0).insets(ins));
        Component field = c.add(box(100, 20), new GridBagLayout.Constraints(1, 0).weight(1, 0).fill(GridBagLayout.Fill.HORIZONTAL).insets(ins));
        Component wide = c.add(box(30, 40), new GridBagLayout.Constraints(0, 1).span(2, 1).fill(GridBagLayout.Fill.HORIZONTAL).insets(ins));
        assertEquals(new Size(150, 60), c.getPreferredSize());
        laidOut(c, 300, 60);
        assertEquals(50, field.getX());
        assertEquals(250, field.getWidth(), "the weighted column takes the extra width");
        assertEquals(300, wide.getWidth());
        assertEquals(50, label.getWidth());
    }

    @Test
    void cardLayoutShowsOne() {
        CardLayout cards = new CardLayout();
        Container c = new Container(cards);
        Component a = c.add(box(10, 10), "a"), b = c.add(box(10, 10), "b");
        laidOut(c, 100, 100);
        cards.show(c, "b");
        assertEquals(false, a.isVisible());
        assertEquals(true, b.isVisible());
        cards.next(c);
        assertEquals(true, a.isVisible());
    }
}
