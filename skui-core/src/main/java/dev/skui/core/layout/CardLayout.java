package dev.skui.core.layout;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;

import java.util.List;

/** Shows one child at a time; children are identified by their layout data (a name). */
public final class CardLayout implements LayoutManager {
    private Object current;

    public void show(Container p, Object name) {
        current = name;
        apply(p);
    }

    public void next(Container p) { step(p, 1); }

    public void previous(Container p) { step(p, -1); }

    private void step(Container p, int d) {
        List<Component> cs = p.getComponents();
        if (cs.isEmpty()) return;
        int i = 0;
        for (int k = 0; k < cs.size(); k++) if (cs.get(k).getLayoutData() != null && cs.get(k).getLayoutData().equals(current)) i = k;
        current = cs.get(Math.floorMod(i + d, cs.size())).getLayoutData();
        apply(p);
    }

    private void apply(Container p) {
        List<Component> cs = p.getComponents();
        if (current == null && !cs.isEmpty()) current = cs.getFirst().getLayoutData();
        for (Component c : cs) c.setVisible(current != null && current.equals(c.getLayoutData()));
        p.revalidate();
    }

    @Override
    public Size preferredSize(Container p) {
        float w = 0, h = 0;
        for (Component c : p.getComponents()) { Size s = c.getPreferredSize(); w = Math.max(w, s.width()); h = Math.max(h, s.height()); }
        Insets in = p.getPadding();
        return new Size(w + in.horizontal(), h + in.vertical());
    }

    @Override
    public void layout(Container p) {
        boolean anyVisible = false;
        for (Component c : p.getComponents()) anyVisible |= c.isVisible();
        if (!anyVisible && !p.getComponents().isEmpty()) apply(p);
        Insets in = p.getPadding();
        for (Component c : p.getComponents()) {
            c.setBounds(in.left(), in.top(), p.getWidth() - in.horizontal(), p.getHeight() - in.vertical());
        }
    }
}
