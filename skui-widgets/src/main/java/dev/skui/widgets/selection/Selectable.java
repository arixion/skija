package dev.skui.widgets.selection;

/**
 * A component whose text can be selected inside a {@link SelectionArea}. Offsets are UTF-16 indices into
 * {@link #selectableText()}; coordinates are the component's own.
 */
public interface Selectable {
    /** The text, as copied. */
    String selectableText();

    /** The offset nearest a point (clamped into the text). */
    int offsetAt(float x, float y);

    /** The word around an offset: {start, end}. */
    int[] wordAt(int offset);

    /** The visual line holding an offset, without its trailing whitespace: {start, end}. */
    int[] lineAt(int offset);

    /** The offset on the line above ({@code dir} -1) or below (+1) nearest {@code x}; -1 past the first or last line. */
    int verticalMove(int offset, int dir, float x);

    /** The x of the caret at an offset. */
    float caretX(int offset);

    /** Highlights [start, end); start == end clears it. {@code active}: the area has the keyboard focus. */
    void setSelectionHighlight(int start, int end, boolean active);
}
