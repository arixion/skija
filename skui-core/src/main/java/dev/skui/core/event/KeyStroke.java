package dev.skui.core.event;

import dev.skui.platform.Keys;
import dev.skui.platform.PlatformEvent.Mods;

import java.util.Locale;

/** A key plus modifiers, e.g. {@code KeyStroke.parse("ctrl+shift+S")}. Used for bindings and accelerators. */
public record KeyStroke(int key, int mods) {
    private static final int RELEVANT = Mods.SHIFT | Mods.CTRL | Mods.ALT | Mods.META;

    public KeyStroke {
        key = Keys.normalize(key);
        mods &= RELEVANT;
    }

    public static KeyStroke of(int key, int mods) { return new KeyStroke(key, mods); }

    /** Parses "ctrl+s", "Ctrl+Shift+Z", "F5", "alt+Enter", "Delete". */
    public static KeyStroke parse(String spec) {
        int mods = 0, key = 0;
        for (String part : spec.split("\\+")) {
            String p = part.trim().toLowerCase(Locale.ROOT);
            switch (p) {
                case "ctrl", "control" -> mods |= Mods.CTRL;
                case "shift" -> mods |= Mods.SHIFT;
                case "alt" -> mods |= Mods.ALT;
                case "meta", "super", "cmd" -> mods |= Mods.META;
                case "enter", "return" -> key = Keys.ENTER;
                case "esc", "escape" -> key = Keys.ESCAPE;
                case "tab" -> key = Keys.TAB;
                case "space" -> key = Keys.SPACE;
                case "delete", "del" -> key = Keys.DELETE;
                case "backspace" -> key = Keys.BACKSPACE;
                case "home" -> key = Keys.HOME;
                case "end" -> key = Keys.END;
                case "up" -> key = Keys.UP;
                case "down" -> key = Keys.DOWN;
                case "left" -> key = Keys.LEFT;
                case "right" -> key = Keys.RIGHT;
                case "pageup" -> key = Keys.PAGE_UP;
                case "pagedown" -> key = Keys.PAGE_DOWN;
                case "insert" -> key = Keys.INSERT;
                default -> {
                    if (p.matches("f([1-9]|1[0-2])")) key = Keys.F1 + Integer.parseInt(p.substring(1)) - 1;
                    else if (p.length() == 1) key = p.charAt(0);
                    else throw new IllegalArgumentException("Unknown key in '" + spec + "': " + part);
                }
            }
        }
        return new KeyStroke(key, mods);
    }

    public boolean matches(KeyEvent e) { return e.isPressed() && e.key() == key && (e.mods() & RELEVANT) == mods; }

    /** "Ctrl+Shift+S" style label for menus. */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        if ((mods & Mods.CTRL) != 0) sb.append("Ctrl+");
        if ((mods & Mods.ALT) != 0) sb.append("Alt+");
        if ((mods & Mods.SHIFT) != 0) sb.append("Shift+");
        if ((mods & Mods.META) != 0) sb.append("Super+");
        return sb.append(Keys.name(key)).toString();
    }
}
