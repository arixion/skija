package dev.skui.platform.wayland;

import dev.skui.platform.linux.ffm.LibC;
import dev.skui.platform.wayland.protocol.WlProxy;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

/**
 * One wl_buffer backed by its own memfd mapping. Pixels are ARGB8888 (BGRA in memory, premultiplied).
 * A buffer is "busy" from attach+commit until the compositor sends {@code release}.
 */
final class ShmBuffer {
    final int width, height, stride;
    final MemorySegment pixels;
    final WlProxy buffer;
    boolean busy;
    boolean retired; // size changed while busy: destroy on release

    ShmBuffer(WlProxy shm, int width, int height) {
        this.width = width;
        this.height = height;
        this.stride = width * 4;
        long size = (long) stride * height;

        int fd;
        try (Arena a = Arena.ofConfined()) {
            fd = LibC.memfdCreate(a.allocateFrom("skui-shm"), LibC.MFD_CLOEXEC);
        }
        if (fd < 0) throw new IllegalStateException("memfd_create failed");
        try {
            if (LibC.ftruncate(fd, size) != 0) throw new IllegalStateException("ftruncate failed");
            MemorySegment map = LibC.mmap(MemorySegment.NULL, size, LibC.PROT_READ | LibC.PROT_WRITE, LibC.MAP_SHARED, fd, 0);
            if (map.address() == LibC.MAP_FAILED.address()) throw new IllegalStateException("mmap failed");
            this.pixels = map.reinterpret(size);

            int argb8888 = shm.iface().enumValue("format", "argb8888");
            WlProxy pool = shm.request("create_pool", fd, (int) size);
            this.buffer = pool.request("create_buffer", 0, width, height, stride, argb8888);
            pool.request("destroy"); // the buffer keeps the pool's memory alive
        } finally {
            LibC.close(fd); // the compositor has its own dup
        }
        buffer.on((p, ev, args) -> {
            if (ev.name().equals("release")) {
                busy = false;
                if (retired) destroy();
            }
        });
    }

    void destroy() {
        if (buffer.isAlive()) buffer.request("destroy");
        LibC.munmap(pixels, pixels.byteSize());
    }
}
