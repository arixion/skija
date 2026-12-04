package dev.skui.core.theme;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ThemeTest {
    @AfterEach
    void reset() { Theme.setCustomizer(null); }

    @Test
    void customizerRecoloursComponentsButKeepsWindowBackground() {
        Theme.setCustomizer(t -> t.withAccent(0xFF2E6B45).withControls(1, 2, 3, 4).withSurfaces(5, 6, 7, 8, 9).withInputs(10, 11));
        Theme d = Theme.dark();
        assertEquals(0xFF2E6B45, d.accent());
        assertEquals(0xFF2E6B45, d.selection());
        assertEquals(1, d.controlBackground());
        assertEquals(4, d.controlBorder());
        assertEquals(5, d.surface());
        assertEquals(7, d.trackBackground());
        assertEquals(10, d.inputBackground());
        assertEquals(0xFF121212, d.windowBackground(), "frame/background untouched");
        assertEquals(0xFFFFFFFF, Theme.light().windowBackground());
        assertNotEquals(Theme.DEFAULT_ACCENT, Theme.light().accent());
        Theme.setCustomizer(null);
        assertEquals(Theme.DEFAULT_ACCENT, Theme.dark().accent());
    }
}
