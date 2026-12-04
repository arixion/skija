package dev.skui.core.dnd;

/** Makes a component a drop target (see {@code Component.setDropHandler}). Called on the UI thread. */
public interface DropHandler {
    /** Whether this component takes the drag; asked when the drag first moves over it (only mime types are known). */
    boolean canAccept(DragData drag);

    /** The drag was dropped on this component; {@code drop} now carries the data. */
    void drop(DragData drop);
}
