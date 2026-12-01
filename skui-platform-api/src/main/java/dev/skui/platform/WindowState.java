package dev.skui.platform;

import java.util.EnumSet;
import java.util.Set;

/**
 * Window-manager state a custom frame needs to draw itself correctly: square corners and no shadow
 * when maximized or snapped/tiled, inactive colours when not focused, which buttons to show.
 */
public record WindowState(boolean maximized, boolean fullscreen, boolean active,
                          boolean tiledTop, boolean tiledBottom, boolean tiledLeft, boolean tiledRight,
                          Set<WindowAction> capabilities) {

    public static final WindowState INITIAL = new WindowState(false, false, true, false, false, false, false,
            EnumSet.allOf(WindowAction.class));

    /** True when the window touches screen edges (maximized, fullscreen or snapped on any side). */
    public boolean isAttached() {
        return maximized || fullscreen || tiledTop || tiledBottom || tiledLeft || tiledRight;
    }

    public boolean can(WindowAction a) { return capabilities.contains(a); }
}
