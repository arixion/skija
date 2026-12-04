package dev.skui.platform.win32;

import dev.skui.platform.Keys;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeySymTest {
    @Test
    void virtualKeysMapOntoXkbKeysyms() {
        assertEquals('a', Win32Window.fixedKeySym('A', 0x1e, false));
        assertEquals('7', Win32Window.fixedKeySym('7', 0x08, false));
        assertEquals('3', Win32Window.fixedKeySym(0x63, 0x51, false)); // numpad 3
        assertEquals(Keys.F5, Win32Window.fixedKeySym(0x74, 0x3f, false));
        assertEquals(Keys.ENTER, Win32Window.fixedKeySym(0x0D, 0x1c, false));
        assertEquals(Keys.KP_ENTER, Win32Window.fixedKeySym(0x0D, 0x11c, true));
        assertEquals(Keys.SHIFT_R, Win32Window.fixedKeySym(0x10, 0x36, false));
        assertEquals(Keys.SHIFT_L, Win32Window.fixedKeySym(0x10, 0x2a, false));
        assertEquals(Keys.CONTROL_R, Win32Window.fixedKeySym(0x11, 0x11d, true));
        assertEquals(Keys.LEFT, Win32Window.fixedKeySym(0x25, 0x14b, true));
        assertEquals(0, Win32Window.fixedKeySym(0xBA, 0x27, false)); // OEM key: the layout decides
    }
}
