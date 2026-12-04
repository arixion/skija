package dev.skui.core.layout;

import dev.skui.core.Container;
import dev.skui.core.geom.Size;

/** Positions a container's visible children within its bounds minus padding. */
public interface LayoutManager {
    Size preferredSize(Container parent);

    default Size minimumSize(Container parent) { return Size.ZERO; }

    void layout(Container parent);

    /** Preferred height of {@code parent} at a given width; layouts with wrapping content override this. */
    default float heightForWidth(Container parent, float width) { return preferredSize(parent).height(); }
}
