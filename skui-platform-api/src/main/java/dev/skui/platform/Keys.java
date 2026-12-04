package dev.skui.platform;

/**
 * Platform-neutral key identifiers. Values are X11/xkb keysyms (a stable, well-documented namespace);
 * non-Linux backends map their virtual-key codes onto them. Letters are reported lowercase.
 */
public final class Keys {
    private Keys() {}

    public static final int BACKSPACE = 0xff08, TAB = 0xff09, ENTER = 0xff0d, ESCAPE = 0xff1b, DELETE = 0xffff;
    public static final int HOME = 0xff50, LEFT = 0xff51, UP = 0xff52, RIGHT = 0xff53, DOWN = 0xff54;
    public static final int PAGE_UP = 0xff55, PAGE_DOWN = 0xff56, END = 0xff57, INSERT = 0xff63, MENU = 0xff67;
    public static final int KP_ENTER = 0xff8d, ISO_LEFT_TAB = 0xfe20, SPACE = 0x20;
    public static final int F1 = 0xffbe, F2 = 0xffbf, F3 = 0xffc0, F4 = 0xffc1, F5 = 0xffc2, F6 = 0xffc3,
            F7 = 0xffc4, F8 = 0xffc5, F9 = 0xffc6, F10 = 0xffc7, F11 = 0xffc8, F12 = 0xffc9;
    public static final int SHIFT_L = 0xffe1, SHIFT_R = 0xffe2, CONTROL_L = 0xffe3, CONTROL_R = 0xffe4,
            ALT_L = 0xffe9, ALT_R = 0xffea, SUPER_L = 0xffeb, SUPER_R = 0xffec;

    /** Lowercases ASCII letters and folds keypad Enter / ISO_Left_Tab, so bindings match reliably. */
    public static int normalize(int keySym) {
        if (keySym >= 'A' && keySym <= 'Z') return keySym + 32;
        if (keySym == KP_ENTER) return ENTER;
        if (keySym == ISO_LEFT_TAB) return TAB;
        return keySym;
    }

    public static boolean isModifier(int keySym) {
        return keySym >= SHIFT_L && keySym <= 0xffee;
    }

    /** Human-readable name for menus and shortcut hints, e.g. "Enter", "F5", "S". */
    public static String name(int keySym) {
        int k = normalize(keySym);
        return switch (k) {
            case BACKSPACE -> "Backspace";
            case TAB -> "Tab";
            case ENTER -> "Enter";
            case ESCAPE -> "Esc";
            case DELETE -> "Delete";
            case HOME -> "Home";
            case END -> "End";
            case LEFT -> "←";
            case RIGHT -> "→";
            case UP -> "↑";
            case DOWN -> "↓";
            case PAGE_UP -> "PgUp";
            case PAGE_DOWN -> "PgDn";
            case INSERT -> "Insert";
            case SPACE -> "Space";
            default -> {
                if (k >= F1 && k <= F12) yield "F" + (k - F1 + 1);
                if (k > 0x20 && k < 0x7f) yield String.valueOf((char) Character.toUpperCase(k));
                yield "0x" + Integer.toHexString(k);
            }
        };
    }
}
