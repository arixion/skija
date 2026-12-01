package dev.skui.platform;

import java.lang.foreign.MemorySegment;

/**
 * Describes how the render layer obtains pixels for a window. Backends expose whichever variants they support.
 */
public sealed interface SurfaceTarget {

    /**
     * CPU pixel buffer. The renderer draws into {@code pixels} (BGRA/RGBA premultiplied, row stride
     * {@code rowBytes}) and then calls {@link #present()}.
     */
    non-sealed interface Raster extends SurfaceTarget {
        /** Resizes/acquires a back buffer of the given device size and returns its memory. */
        MemorySegment acquire(int deviceWidth, int deviceHeight);

        int rowBytes();

        PixelFormat format();

        void present();
    }

    /** OpenGL/GLES context owned by the backend (EGL, WGL, GLX). */
    non-sealed interface OpenGL extends SurfaceTarget {
        void makeCurrent();

        void resize(int deviceWidth, int deviceHeight);

        void swapBuffers();
    }

    enum PixelFormat { BGRA_8888, RGBA_8888 }
}
