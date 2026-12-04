package dev.skui.core.window;

import dev.skui.platform.HitRegion;
import dev.skui.platform.Insets;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.WindowAction;
import dev.skui.platform.WindowState;
import dev.skui.platform.headless.HeadlessPlatform;
import dev.skui.platform.headless.HeadlessWindow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.foreign.ValueLayout;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FrameWindowTest {

    private HeadlessPlatform platform;
    private FrameWindow frame;
    private HeadlessWindow win;

    @BeforeEach
    void setUp() {
        platform = new HeadlessPlatform();
        frame = new FrameWindow(platform, "Test", 400, 300, (g, w, h) -> g.clear(0xFF00FF00));
        frame.setUiScale(1); // geometry assertions below are in unscaled units
        win = (HeadlessWindow) frame.nativeWindow();
    }

    @AfterEach
    void tearDown() {
        frame.close();
        platform.close();
    }

    private static WindowState state(boolean max, boolean tiledLeft, Set<WindowAction> caps) {
        return new WindowState(max, false, true, tiledLeft, tiledLeft, tiledLeft, false, caps);
    }

    @Test
    void floatingWindowHasShadowMarginsAroundVisibleFrame() {
        Insets m = win.frameMargins();
        assertTrue(m.left() > 0 && m.top() > 0);
        assertEquals(400 + m.left() + m.right(), win.width());
        assertEquals(300, frame.contentHeight() + FrameWindow.TITLE_HEIGHT, 0.01);
    }

    @Test
    void uiScaleEnlargesTitleBarAndShrinksContentUnits() {
        frame.setUiScale(1.25f);
        Insets m = win.frameMargins();
        assertEquals(400 / 1.25f, frame.contentWidth(), 0.01);
        assertEquals((300 - FrameWindow.TITLE_HEIGHT * 1.25f) / 1.25f, frame.contentHeight(), 0.01);
        double by = m.top() + FrameWindow.TITLE_HEIGHT * 1.25 / 2;
        double close = m.left() + (400 / 1.25 - FrameWindow.BUTTON_INSET) * 1.25;
        assertEquals(HitRegion.CLOSE_BUTTON, win.hitTest(close, by));
        assertEquals(HitRegion.CAPTION, win.hitTest(m.left() + 100, m.top() + FrameWindow.TITLE_HEIGHT * 1.25 - 2));
        assertEquals(HitRegion.CLIENT, win.hitTest(m.left() + 100, m.top() + FrameWindow.TITLE_HEIGHT * 1.25 + 2));
    }

    @Test
    void hitTestMapsFrameRegions() {
        Insets m = win.frameMargins();
        double fx = m.left(), fy = m.top();
        double by = fy + FrameWindow.TITLE_HEIGHT / 2;
        double b0 = 400 - FrameWindow.BUTTON_INSET, step = FrameWindow.BUTTON_SPACING;
        assertEquals(HitRegion.CAPTION, win.hitTest(fx + 100, fy + 15));
        assertEquals(HitRegion.CLIENT, win.hitTest(fx + 200, fy + 150));
        assertEquals(HitRegion.CLOSE_BUTTON, win.hitTest(fx + b0, by));
        assertEquals(HitRegion.MAXIMIZE_BUTTON, win.hitTest(fx + b0 - step, by));
        assertEquals(HitRegion.MINIMIZE_BUTTON, win.hitTest(fx + b0 - 2 * step, by));
        // Edges and corners, including just outside the visible frame
        assertEquals(HitRegion.RESIZE_LEFT, win.hitTest(fx + 1, fy + 150));
        assertEquals(HitRegion.RESIZE_LEFT, win.hitTest(fx - 6, fy + 150));
        assertEquals(HitRegion.RESIZE_BOTTOM_RIGHT, win.hitTest(fx + 398, fy + 298));
        assertEquals(HitRegion.RESIZE_TOP_LEFT, win.hitTest(fx + 2, fy + 10));
        assertEquals(HitRegion.NOWHERE, win.hitTest(2, 2)); // deep in the shadow
    }

    @Test
    void maximizedWindowDropsMarginsAndResizeEdges() {
        win.setState(state(true, false, EnumSet.allOf(WindowAction.class)));
        assertEquals(Insets.ZERO, win.frameMargins());
        assertEquals(400, win.width());
        assertEquals(HitRegion.CAPTION, win.hitTest(1, 10));       // was resize when floating
        assertEquals(HitRegion.CLIENT, win.hitTest(1, 150));
    }

    @Test
    void tiledSidesCannotBeResized() {
        win.setState(state(false, true, EnumSet.allOf(WindowAction.class))); // snapped to the left half
        Insets m = win.frameMargins();
        assertEquals(0, m.left());
        assertEquals(0, m.top());
        assertTrue(m.right() > 0);
        assertEquals(HitRegion.CLIENT, win.hitTest(1, 150));
        assertEquals(HitRegion.RESIZE_RIGHT, win.hitTest(399, 150));
    }

    @Test
    void buttonsFollowWindowManagerCapabilities() {
        win.setState(state(false, false, EnumSet.of(WindowAction.WINDOW_MENU)));
        Insets m = win.frameMargins();
        double by = m.top() + FrameWindow.TITLE_HEIGHT / 2, b0 = m.left() + 400 - FrameWindow.BUTTON_INSET;
        assertEquals(HitRegion.CLOSE_BUTTON, win.hitTest(b0, by));
        assertEquals(HitRegion.CAPTION, win.hitTest(b0 - FrameWindow.BUTTON_SPACING, by)); // maximize hidden
    }

    @Test
    void cornersAreTransparentWhenFloatingAndOpaqueWhenMaximized() {
        Insets m = win.frameMargins();
        win.dispatch(new PlatformEvent.FrameRequested(0));
        assertTrue(alphaAt(m.left(), m.top()) < 40, "rounded corner should be cut out (only faint shadow behind)");
        assertEquals(255, alphaAt(m.left() + 200, m.top() + 150));

        win.setState(state(true, false, EnumSet.allOf(WindowAction.class)));
        win.dispatch(new PlatformEvent.FrameRequested(0));
        assertEquals(255, alphaAt(0, 0), "maximized windows have square corners");
    }

    @Test
    void contentReceivesContentRelativeCoordinates() {
        double[] seen = new double[2];
        FrameWindow f = new FrameWindow(platform, "c", 300, 200, new FrameWindow.Content() {
            @Override public void paint(dev.skui.render.Graphics g, float w, float h) {}
            @Override public void onEvent(FrameWindow fw, PlatformEvent e) {
                if (e instanceof PlatformEvent.MouseMoved mm) { seen[0] = mm.x(); seen[1] = mm.y(); }
            }
        });
        f.setUiScale(1);
        HeadlessWindow w = (HeadlessWindow) f.nativeWindow();
        Insets m = w.frameMargins();
        w.dispatch(new PlatformEvent.MouseMoved(m.left() + 50, m.top() + FrameWindow.TITLE_HEIGHT + 30, 0));
        assertArrayEquals(new double[]{50, 30}, seen, 0.001);
        f.close();
    }

    private int alphaAt(int x, int y) {
        long off = (long) y * win.rowBytes() + x * 4L + 3; // RGBA
        return Byte.toUnsignedInt(win.pixels().get(ValueLayout.JAVA_BYTE, off));
    }
}
