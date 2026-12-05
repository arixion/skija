package dev.skui.platform.linux.ffm;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.*;

/** The handful of POSIX/Linux calls the Wayland backend needs. */
public final class LibC {
    public static final int POLLIN = 0x1, POLLERR = 0x8, POLLHUP = 0x10;
    public static final int EFD_CLOEXEC = 0x80000, EFD_NONBLOCK = 0x800;
    public static final int MFD_CLOEXEC = 0x1;
    public static final int PROT_READ = 0x1, PROT_WRITE = 0x2, MAP_SHARED = 0x1, MAP_PRIVATE = 0x2;
    public static final int O_CLOEXEC = 0x80000, O_NONBLOCK = 0x800;
    public static final MemorySegment MAP_FAILED = MemorySegment.ofAddress(-1L);

    private static final SymbolLookup C = Native.LINKER.defaultLookup();

    private static final MethodHandle POLL = Native.downcall(C, "poll", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT));
    private static final MethodHandle EVENTFD = Native.downcall(C, "eventfd", FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT));
    private static final MethodHandle READ = Native.downcall(C, "read", FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG));
    private static final MethodHandle WRITE = Native.downcall(C, "write", FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG));
    private static final MethodHandle CLOSE = Native.downcall(C, "close", FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private static final MethodHandle MEMFD_CREATE = Native.downcall(C, "memfd_create", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
    private static final MethodHandle FTRUNCATE = Native.downcall(C, "ftruncate", FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_LONG));
    private static final MethodHandle MMAP = Native.downcall(C, "mmap", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_LONG, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_LONG));
    private static final MethodHandle PIPE2 = Native.downcall(C, "pipe2", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
    private static final MethodHandle MUNMAP = Native.downcall(C, "munmap", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG));

    private LibC() {}

    public static int poll(MemorySegment fds, long nfds, int timeoutMs) {
        try { return (int) POLL.invokeExact(fds, nfds, timeoutMs); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int eventfd(int initval, int flags) {
        try { return (int) EVENTFD.invokeExact(initval, flags); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static long read(int fd, MemorySegment buf, long count) {
        try { return (long) READ.invokeExact(fd, buf, count); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static long write(int fd, MemorySegment buf, long count) {
        try { return (long) WRITE.invokeExact(fd, buf, count); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int close(int fd) {
        try { return (int) CLOSE.invokeExact(fd); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int memfdCreate(MemorySegment name, int flags) {
        try { return (int) MEMFD_CREATE.invokeExact(name, flags); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static int ftruncate(int fd, long length) {
        try { return (int) FTRUNCATE.invokeExact(fd, length); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    public static MemorySegment mmap(MemorySegment addr, long length, int prot, int flags, int fd, long offset) {
        try { return (MemorySegment) MMAP.invokeExact(addr, length, prot, flags, fd, offset); } catch (Throwable t) { throw Native.rethrow(t); }
    }

    /** Returns {readFd, writeFd}. */
    public static int[] pipe(int flags) {
        try (Arena a = java.lang.foreign.Arena.ofConfined()) {
            MemorySegment fds = a.allocate(JAVA_INT, 2);
            int rc = (int) PIPE2.invokeExact(fds, flags);
            if (rc != 0) throw new IllegalStateException("pipe2 failed");
            return new int[]{fds.getAtIndex(JAVA_INT, 0), fds.getAtIndex(JAVA_INT, 1)};
        } catch (Throwable t) { throw Native.rethrow(t); }
    }

    /** Writes the whole buffer, retrying on short writes. Returns false on error. */
    public static boolean writeFully(int fd, byte[] data) {
        try (Arena a = java.lang.foreign.Arena.ofConfined()) {
            MemorySegment buf = a.allocate(Math.max(1, data.length));
            MemorySegment.copy(data, 0, buf, JAVA_BYTE, 0, data.length);
            long off = 0;
            while (off < data.length) {
                long n = write(fd, buf.asSlice(off), data.length - off);
                if (n <= 0) return false;
                off += n;
            }
            return true;
        }
    }

    public static int munmap(MemorySegment addr, long length) {
        try { return (int) MUNMAP.invokeExact(addr, length); } catch (Throwable t) { throw Native.rethrow(t); }
    }
}
