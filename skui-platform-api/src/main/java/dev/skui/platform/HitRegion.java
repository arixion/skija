package dev.skui.platform;

/**
 * What a point of a custom-framed window means to the window manager. The toolkit draws the frame;
 * the platform uses these answers to provide native behaviour (drag-to-move with edge snapping,
 * double-click to maximize, window menu, resizing). Mirrors Win32 {@code WM_NCHITTEST} results.
 */
public enum HitRegion {
    /** Ordinary content: events go to the application. */
    CLIENT,
    /** Title bar / drag area: press-drag moves, double-click maximizes, right-click opens the window menu. */
    CAPTION,
    MINIMIZE_BUTTON,
    MAXIMIZE_BUTTON,
    CLOSE_BUTTON,
    RESIZE_TOP, RESIZE_BOTTOM, RESIZE_LEFT, RESIZE_RIGHT,
    RESIZE_TOP_LEFT, RESIZE_TOP_RIGHT, RESIZE_BOTTOM_LEFT, RESIZE_BOTTOM_RIGHT,
    /** Transparent shadow area: neither content nor frame. */
    NOWHERE;

    public boolean isResize() {
        return ordinal() >= RESIZE_TOP.ordinal() && ordinal() <= RESIZE_BOTTOM_RIGHT.ordinal();
    }

    public boolean isFrameButton() {
        return this == MINIMIZE_BUTTON || this == MAXIMIZE_BUTTON || this == CLOSE_BUTTON;
    }

    public ResizeEdge toResizeEdge() {
        return switch (this) {
            case RESIZE_TOP -> ResizeEdge.TOP;
            case RESIZE_BOTTOM -> ResizeEdge.BOTTOM;
            case RESIZE_LEFT -> ResizeEdge.LEFT;
            case RESIZE_RIGHT -> ResizeEdge.RIGHT;
            case RESIZE_TOP_LEFT -> ResizeEdge.TOP_LEFT;
            case RESIZE_TOP_RIGHT -> ResizeEdge.TOP_RIGHT;
            case RESIZE_BOTTOM_LEFT -> ResizeEdge.BOTTOM_LEFT;
            case RESIZE_BOTTOM_RIGHT -> ResizeEdge.BOTTOM_RIGHT;
            default -> throw new IllegalStateException(this + " is not a resize region");
        };
    }

    public CursorShape resizeCursor() {
        return switch (this) {
            case RESIZE_TOP -> CursorShape.RESIZE_N;
            case RESIZE_BOTTOM -> CursorShape.RESIZE_S;
            case RESIZE_LEFT -> CursorShape.RESIZE_W;
            case RESIZE_RIGHT -> CursorShape.RESIZE_E;
            case RESIZE_TOP_LEFT -> CursorShape.RESIZE_NW;
            case RESIZE_TOP_RIGHT -> CursorShape.RESIZE_NE;
            case RESIZE_BOTTOM_LEFT -> CursorShape.RESIZE_SW;
            case RESIZE_BOTTOM_RIGHT -> CursorShape.RESIZE_SE;
            default -> CursorShape.DEFAULT;
        };
    }
}
