package dev.skui.core.layout;

/** Swing-style BoxLayout: a {@link FlexLayout} with Swing's axis names. Combine with {@link dev.skui.core.Spacer}. */
public final class BoxLayout extends FlexLayout {
    public static final int X_AXIS = 0, Y_AXIS = 1;

    public BoxLayout(int axis) { this(axis, 0); }

    public BoxLayout(int axis, float gap) {
        super(axis == X_AXIS ? Direction.ROW : Direction.COLUMN, gap);
        align(Align.START);
    }
}
