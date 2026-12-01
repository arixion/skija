package dev.skui.platform.linux.portal;

import dev.skui.platform.Appearance.ColorScheme;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PortalAppearanceTest {

    @Test
    void colorSchemeValuesFollowPortalSpec() {
        assertEquals(ColorScheme.NO_PREFERENCE, PortalAppearance.scheme(0));
        assertEquals(ColorScheme.DARK, PortalAppearance.scheme(1));
        assertEquals(ColorScheme.LIGHT, PortalAppearance.scheme(2));
    }

    @Test
    void accentColorConvertsAndRejectsOutOfRange() {
        // GNOME "blue" as reported on this machine
        assertEquals(0xFF3584E4, PortalAppearance.accent(List.of(0.20784313976764679, 0.51764708757400513, 0.89411765336990356)));
        assertEquals(0, PortalAppearance.accent(List.of(-1.0, 0.5, 0.5)), "out of range means unset");
        assertEquals(0, PortalAppearance.accent(null));
    }
}
