package dev.skui.render;

import dev.skui.platform.NativeWindow;
import dev.skui.platform.SurfaceTarget;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.Surface;

import java.lang.foreign.MemorySegment;
import java.util.function.Consumer;

/**
 * Owns the Skija surface for one window and recreates it when the window's device size changes.
 * Phase 0 supports {@link SurfaceTarget.Raster}; the OpenGL path is added with the EGL backend.
 */
public final class RenderContext implements AutoCloseable {

    private final NativeWindow window;
    private Surface surface;
    private int deviceWidth = -1, deviceHeight = -1;
    private long boundAddress;

    public RenderContext(NativeWindow window) {
        this.window = window;
    }

    /**
     * Draws one frame. The canvas is pre-scaled so {@code painter} works in logical pixels.
     */
    public void frame(Consumer<Graphics> painter) {
        int dw = Math.max(1, Math.round(window.width() * window.scale()));
        int dh = Math.max(1, Math.round(window.height() * window.scale()));

        switch (window.surfaceTarget()) {
            case SurfaceTarget.Raster raster -> {
                MemorySegment pixels = raster.acquire(dw, dh);
                ensureRasterSurface(raster, pixels, dw, dh);
                paint(painter);
                raster.present();
            }
            case SurfaceTarget.OpenGL gl ->
                    throw new UnsupportedOperationException("OpenGL surfaces arrive with the EGL backend (phase 2)");
        }
    }

    private void ensureRasterSurface(SurfaceTarget.Raster raster, MemorySegment pixels, int dw, int dh) {
        // Backends may hand out a different buffer each frame (double-buffering), so rebind on address change.
        if (surface != null && dw == deviceWidth && dh == deviceHeight && pixels.address() == boundAddress) {
            return;
        }
        if (surface != null) surface.close();
        ColorType ct = switch (raster.format()) {
            case BGRA_8888 -> ColorType.BGRA_8888;
            case RGBA_8888 -> ColorType.RGBA_8888;
        };
        ImageInfo info = new ImageInfo(dw, dh, ct, ColorAlphaType.PREMUL);
        surface = Surface.wrapPixels(info, pixels.address(), raster.rowBytes());
        deviceWidth = dw;
        deviceHeight = dh;
        boundAddress = pixels.address();
    }

    private void paint(Consumer<Graphics> painter) {
        Canvas canvas = surface.getCanvas();
        int save = canvas.save();
        try {
            canvas.scale(window.scale(), window.scale());
            painter.accept(new Graphics(canvas));
        } finally {
            canvas.restoreToCount(save);
        }
    }

    /** The current surface, or {@code null} before the first frame. Exposed for snapshots and tests. */
    public Surface surface() {
        return surface;
    }

    @Override
    public void close() {
        if (surface != null) {
            surface.close();
            surface = null;
        }
    }
}
