package dev.skui.render;

import dev.skui.platform.Platform;
import dev.skui.platform.WindowSpec;
import dev.skui.platform.headless.HeadlessPlatform;
import dev.skui.platform.headless.HeadlessWindow;
import org.junit.jupiter.api.Test;

import java.lang.foreign.ValueLayout;

import static org.junit.jupiter.api.Assertions.*;

class RenderContextTest {

    @Test
    void serviceLoaderFindsHeadlessPlatform() {
        try (Platform p = Platform.load()) {
            assertEquals("headless", p.id());
        }
    }

    @Test
    void drawsIntoRasterTargetAtDeviceScale() {
        try (HeadlessPlatform platform = new HeadlessPlatform()) {
            HeadlessWindow w = platform.createWindow(WindowSpec.of("t", 10, 10), (win, e) -> {}, 2f);
            try (RenderContext ctx = new RenderContext(w)) {
                ctx.frame(g -> {
                    g.clear(0xFFFFFFFF);
                    g.color(0xFFFF0000).fillRect(5, 0, 5, 10); // right half red, in logical px
                });
            }
            assertEquals(20, w.deviceWidth());
            assertEquals(1, w.presentCount());
            assertArrayEquals(new int[]{255, 255, 255, 255}, rgbaAt(w, 2, 2));
            assertArrayEquals(new int[]{255, 0, 0, 255}, rgbaAt(w, 15, 2));
        }
    }

    @Test
    void recreatesSurfaceOnResize() {
        try (HeadlessPlatform platform = new HeadlessPlatform()) {
            HeadlessWindow w = platform.createWindow(WindowSpec.of("t", 10, 10), (win, e) -> {});
            try (RenderContext ctx = new RenderContext(w)) {
                ctx.frame(g -> g.clear(0xFF000000));
                w.resize(30, 20);
                ctx.frame(g -> g.clear(0xFF00FF00));
                assertEquals(30, ctx.surface().getWidth());
                assertArrayEquals(new int[]{0, 255, 0, 255}, rgbaAt(w, 29, 19));
            }
        }
    }

    private static int[] rgbaAt(HeadlessWindow w, int x, int y) {
        long off = (long) y * w.rowBytes() + x * 4L;
        int[] px = new int[4];
        for (int i = 0; i < 4; i++) px[i] = Byte.toUnsignedInt(w.pixels().get(ValueLayout.JAVA_BYTE, off + i));
        return px;
    }
}
