package dev.skui.core.event;

import dev.skui.platform.Keys;

/**
 * Keyboard event. PRESSED/RELEASED carry a normalized {@link Keys} keysym; TYPED carries committed text
 * (after layout, compose and IME processing) and is what text inputs should insert.
 */
public final class KeyEvent extends InputEvent {
    public enum Type { PRESSED, RELEASED, TYPED }

    private final Type type;
    private final int key;
    private final String text;
    private final boolean repeat;

    public KeyEvent(Type type, int key, String text, boolean repeat, int mods) {
        super(mods);
        this.type = type;
        this.key = Keys.normalize(key);
        this.text = text;
        this.repeat = repeat;
    }

    public Type type() { return type; }
    public int key() { return key; }
    public String text() { return text; }
    public boolean isRepeat() { return repeat; }
    public boolean isPressed() { return type == Type.PRESSED; }
    public boolean is(int keySym) { return type == Type.PRESSED && key == keySym; }

    @Override public String toString() { return "KeyEvent[" + type + " " + (text != null ? '"' + text + '"' : Keys.name(key)) + " mods=" + mods() + "]"; }
}
