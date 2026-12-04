package dev.skui.core;

import dev.skui.core.geom.Size;
import dev.skui.core.layout.FlexLayout;

/** Invisible filler: a fixed strut, or glue that grows in a {@link FlexLayout}/{@link dev.skui.core.layout.BoxLayout}. */
public final class Spacer extends Component {
    private final float w, h;

    public Spacer(float w, float h) { this.w = w; this.h = h; }

    /** Expands to take free space along the layout's main axis. */
    public static Spacer glue() {
        Spacer s = new Spacer(0, 0);
        s.setLayoutData(FlexLayout.Flex.GROW);
        return s;
    }

    public static Spacer horizontal(float w) { return new Spacer(w, 0); }

    public static Spacer vertical(float h) { return new Spacer(0, h); }

    @Override protected Size computePreferredSize() { return new Size(w, h); }
}
