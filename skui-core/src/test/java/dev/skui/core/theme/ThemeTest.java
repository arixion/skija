package dev.skui.core.theme;

import dev.skui.core.window.FrameWindow;
import dev.skui.platform.Appearance;
import dev.skui.platform.Appearance.ColorScheme;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.headless.HeadlessPlatform;
import dev.skui.platform.headless.HeadlessWindow;
import org.junit.jupiter.api.Test;

import java.lang.foreign.ValueLayout;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ThemeTest {

    @Test
    void themeFollowsSystemColorSchemeAndAccent() {
        assertFalse(Theme.fromAppearance(Appearance.DEFAULT).isDark(), "no preference → light");
        Theme dark = Theme.fromAppearance(new Appearance(ColorScheme.DARK, 0xFFE66100, false));
        assertTrue(dark.isDark());
        assertEquals(0xFFE66100, dark.accent());
        assertEquals(Theme.DEFAULT_ACCENT, Theme.fromAppearance(Appearance.DEFAULT).accent());
    }

    @Test
    void highContrastStrengthensSecondaryText() {
        Theme normal = Theme.light(Theme.DEFAULT_ACCENT, false), hc = Theme.light(Theme.DEFAULT_ACCENT, true);
        assertNotEquals(normal.text(), normal.secondaryText());
        assertEquals(hc.text(), hc.secondaryText());
    }

    @Test
    void textOnAccentStaysReadable() {
        assertEquals(0xFFFFFFFF, Colors.readableOn(0xFF3584E4)); // blue → white text
        assertEquals(0xFF1E1E22, Colors.readableOn(0xFFF6D32D)); // yellow → dark text
    }

    @Test
    void mixBlendsChannels() {
        assertEquals(0xFF808080, Colors.mix(0xFF000000, 0xFFFFFFFF, 0.5f));
        assertEquals(0xFF000000, Colors.mix(0xFF000000, 0xFFFFFFFF, 0f));
    }

    @Test
    void frameWindowSwitchesLiveAndRepaintsInNewColours() {
        HeadlessPlatform platform = new HeadlessPlatform();
        List<Theme> seen = new ArrayList<>();
        FrameWindow frame = new FrameWindow(platform, "t", 200, 120, new FrameWindow.Content() {
            @Override public void paint(dev.skui.render.Graphics g, float w, float h) {}
            @Override public void onThemeChanged(FrameWindow f, Theme t) { seen.add(t); }
        });
        HeadlessWindow win = (HeadlessWindow) frame.nativeWindow();
        assertFalse(frame.theme().isDark());

        platform.setAppearance(new Appearance(ColorScheme.DARK, 0, false));
        assertTrue(frame.theme().isDark());
        assertEquals(1, seen.size());

        win.dispatch(new PlatformEvent.FrameRequested(0));
        var m = win.frameMargins();
        int px = pixel(win, m.left() + 100, m.top() + 10); // title bar area
        assertEquals(Theme.dark().windowBackground() & 0xFFFFFF, rgb(px), "title bar uses the dark window background");

        frame.setTheme(Theme.light());              // pinned: ignores the system from now on
        platform.setAppearance(new Appearance(ColorScheme.DARK, 0xFF2EC27E, false));
        assertFalse(frame.theme().isDark());

        frame.followSystemTheme();
        assertTrue(frame.theme().isDark());
        assertEquals(0xFF2EC27E, frame.theme().accent());

        frame.close();
        platform.setAppearance(Appearance.DEFAULT); // listener removed on close: no callbacks into a closed window
        assertEquals(3, seen.size());
        platform.close();
    }

    /** Headless buffers are RGBA bytes; returns 0xRRGGBB. */
    private static int pixel(HeadlessWindow w, int x, int y) {
        long off = (long) y * w.rowBytes() + x * 4L;
        int r = Byte.toUnsignedInt(w.pixels().get(ValueLayout.JAVA_BYTE, off));
        int g = Byte.toUnsignedInt(w.pixels().get(ValueLayout.JAVA_BYTE, off + 1));
        int b = Byte.toUnsignedInt(w.pixels().get(ValueLayout.JAVA_BYTE, off + 2));
        return (r << 16) | (g << 8) | b;
    }

    private static int rgb(int px) { return px & 0xFFFFFF; }
}
