package dev.skui.core.event;

import dev.skui.platform.PlatformEvent.Mods;

/** Base of toolkit input events. Handlers {@link #consume()} an event to stop it propagating further. */
public abstract class InputEvent {
    private final int mods;
    private boolean consumed;

    protected InputEvent(int mods) { this.mods = mods; }

    public int mods() { return mods; }
    public boolean isShift() { return (mods & Mods.SHIFT) != 0; }
    public boolean isCtrl() { return (mods & Mods.CTRL) != 0; }
    public boolean isAlt() { return (mods & Mods.ALT) != 0; }
    public boolean isMeta() { return (mods & Mods.META) != 0; }
    /** Ctrl on Linux/Windows, Cmd on macOS: the platform's shortcut modifier. */
    public boolean isShortcut() { return isCtrl() || isMeta(); }

    public void consume() { consumed = true; }
    public boolean isConsumed() { return consumed; }
}
