package dev.skui.core;

import dev.skui.core.theme.Theme;
import dev.skui.platform.CursorShape;

/** What a {@link RootPane} needs from the window hosting it. */
public interface RootHost {
    Theme theme();

    void requestFrame();

    void setCursor(CursorShape cursor);

    boolean isActive();
}
