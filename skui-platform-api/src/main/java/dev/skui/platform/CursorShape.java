package dev.skui.platform;

/** Platform-neutral cursor shapes (mapped to wp_cursor_shape_v1, Win32 IDC_*, NSCursor, …). */
public enum CursorShape {
    DEFAULT, POINTER, TEXT, CROSSHAIR, WAIT, PROGRESS, MOVE, GRAB, GRABBING, NOT_ALLOWED,
    RESIZE_N, RESIZE_S, RESIZE_E, RESIZE_W, RESIZE_NE, RESIZE_NW, RESIZE_SE, RESIZE_SW,
    RESIZE_COL, RESIZE_ROW, HIDDEN
}
