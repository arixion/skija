package dev.skui.terminal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

/**
 * A pseudo-terminal on Linux and macOS: {@code posix_openpt} for the terminal, {@code posix_spawnp} (in a new
 * session, with the terminal as its standard streams) for the program. No fork from the JVM.
 */
final class PosixPty implements Pty {
    private static final boolean MAC = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("mac");
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup LIBC = LINKER.defaultLookup();

    private static MethodHandle fn(String name, FunctionDescriptor d, Linker.Option... o) {
        return LINKER.downcallHandle(LIBC.find(name).orElseThrow(() -> new UnsatisfiedLinkError(name)), d, o);
    }

    private static final MethodHandle posix_openpt = fn("posix_openpt", FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private static final MethodHandle grantpt = fn("grantpt", FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private static final MethodHandle unlockpt = fn("unlockpt", FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private static final MethodHandle ptsname = fn("ptsname", FunctionDescriptor.of(ADDRESS, JAVA_INT));
    private static final MethodHandle ioctl = fn("ioctl", FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_LONG, ADDRESS), Linker.Option.firstVariadicArg(2));
    private static final MethodHandle fcntl = fn("fcntl", FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT), Linker.Option.firstVariadicArg(2));
    private static final MethodHandle fa_init = fn("posix_spawn_file_actions_init", FunctionDescriptor.of(JAVA_INT, ADDRESS));
    private static final MethodHandle fa_addopen = fn("posix_spawn_file_actions_addopen", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT));
    private static final MethodHandle fa_adddup2 = fn("posix_spawn_file_actions_adddup2", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT));
    private static final MethodHandle fa_destroy = fn("posix_spawn_file_actions_destroy", FunctionDescriptor.of(JAVA_INT, ADDRESS));
    private static final MethodHandle attr_init = fn("posix_spawnattr_init", FunctionDescriptor.of(JAVA_INT, ADDRESS));
    private static final MethodHandle attr_setflags = fn("posix_spawnattr_setflags", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_SHORT));
    private static final MethodHandle attr_destroy = fn("posix_spawnattr_destroy", FunctionDescriptor.of(JAVA_INT, ADDRESS));
    private static final MethodHandle posix_spawnp = fn("posix_spawnp", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS));
    private static final MethodHandle read = fn("read", FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG));
    private static final MethodHandle write = fn("write", FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG));
    private static final MethodHandle close = fn("close", FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private static final MethodHandle waitpid = fn("waitpid", FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT));
    private static final MethodHandle kill = fn("kill", FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT));

    private static final int O_RDWR = 2, O_NOCTTY = MAC ? 0x20000 : 0x100;
    private static final long TIOCSWINSZ = MAC ? 0x80087467L : 0x5414L;
    private static final short POSIX_SPAWN_SETSID = (short) (MAC ? 0x400 : 0x80);
    private static final int F_SETFD = 2, FD_CLOEXEC = 1, WNOHANG = 1, SIGHUP = 1, SIGKILL = 9;

    private final int master, pid;
    private final InputStream output;
    private final OutputStream input;
    private volatile Integer exit;

    private PosixPty(int master, int pid) {
        this.master = master;
        this.pid = pid;
        output = new InputStream() {
            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override public int read(byte[] b, int off, int len) {
                if (len == 0) return 0;
                try (Arena a = Arena.ofConfined()) {
                    MemorySegment buf = a.allocate(len);
                    long n = (long) call(read, master, buf, (long) len);
                    if (n <= 0) return -1; // EIO once the program and its children have closed the terminal
                    MemorySegment.copy(buf, ValueLayout.JAVA_BYTE, 0, b, off, (int) n);
                    return (int) n;
                }
            }
        };
        input = new OutputStream() {
            @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }

            @Override public void write(byte[] b, int off, int len) throws IOException {
                try (Arena a = Arena.ofConfined()) {
                    MemorySegment buf = a.allocate(Math.max(1, len));
                    MemorySegment.copy(b, off, buf, ValueLayout.JAVA_BYTE, 0, len);
                    long done = 0;
                    while (done < len) {
                        long n = (long) call(write, master, buf.asSlice(done), len - done);
                        if (n <= 0) throw new IOException("The terminal is closed");
                        done += n;
                    }
                }
            }
        };
    }

    static PosixPty start(List<String> command, Path dir, Map<String, String> env, int cols, int rows) throws IOException {
        int master = (int) call(posix_openpt, O_RDWR | O_NOCTTY);
        if (master < 0) throw new IOException("posix_openpt failed");
        call(fcntl, master, F_SETFD, FD_CLOEXEC); // other programs we start must not hold it
        try (Arena a = Arena.ofConfined()) {
            if ((int) call(grantpt, master) != 0 || (int) call(unlockpt, master) != 0) throw new IOException("Could not unlock the pty");
            MemorySegment name = (MemorySegment) call(ptsname, master);
            if (name.equals(MemorySegment.NULL)) throw new IOException("ptsname failed");
            String slave = name.reinterpret(256).getString(0);
            setSize(master, cols, rows);

            // glibc's posix_spawn_file_actions_t is 80 bytes and posix_spawnattr_t 336; macOS uses a pointer each
            MemorySegment fa = a.allocate(512, 16), attr = a.allocate(512, 16);
            call(fa_init, fa);
            call(attr_init, attr);
            try {
                call(attr_setflags, attr, POSIX_SPAWN_SETSID);
                // in the new session, the first terminal opened becomes the controlling terminal (Linux)
                // ponytail: macOS doesn't make it the controlling terminal this way, so job control (Ctrl+Z) is limited there
                call(fa_addopen, fa, 0, a.allocateFrom(slave), O_RDWR, 0);
                call(fa_adddup2, fa, 0, 1);
                call(fa_adddup2, fa, 0, 2);
                // posix_spawn has no portable chdir action (addchdir_np needs glibc 2.29 / macOS 10.15): sh does the cd
                List<String> cmd = dir == null ? command : List.of("/bin/sh", "-c", "cd \"$0\" && exec \"$@\"", dir.toAbsolutePath().toString());
                if (dir != null) cmd = concat(cmd, command);
                MemorySegment argv = strings(a, cmd);
                MemorySegment envp = strings(a, environment(env));
                MemorySegment pidOut = a.allocate(JAVA_INT);
                int rc = (int) call(posix_spawnp, pidOut, a.allocateFrom(cmd.getFirst()), fa, attr, argv, envp);
                if (rc != 0) throw new IOException("Could not start " + command.getFirst() + " (error " + rc + ")");
                return new PosixPty(master, pidOut.get(JAVA_INT, 0));
            } finally {
                call(fa_destroy, fa);
                call(attr_destroy, attr);
            }
        } catch (IOException | RuntimeException e) {
            call(close, master);
            throw e;
        }
    }

    private static List<String> concat(List<String> a, List<String> b) {
        java.util.ArrayList<String> l = new java.util.ArrayList<>(a);
        l.addAll(b);
        return l;
    }

    private static List<String> environment(Map<String, String> extra) {
        TreeMap<String, String> all = new TreeMap<>(System.getenv());
        all.putAll(extra);
        return all.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList();
    }

    /** A NULL-terminated array of C strings. */
    private static MemorySegment strings(Arena a, List<String> list) {
        MemorySegment arr = a.allocate(ADDRESS, list.size() + 1);
        for (int i = 0; i < list.size(); i++) arr.setAtIndex(ADDRESS, i, a.allocateFrom(list.get(i), StandardCharsets.UTF_8));
        arr.setAtIndex(ADDRESS, list.size(), MemorySegment.NULL);
        return arr;
    }

    private static void setSize(int fd, int cols, int rows) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment ws = a.allocate(8, 2); // struct winsize { unsigned short row, col, xpixel, ypixel }
            ws.set(JAVA_SHORT, 0, (short) Math.clamp(rows, 1, 32767));
            ws.set(JAVA_SHORT, 2, (short) Math.clamp(cols, 1, 32767));
            call(ioctl, fd, TIOCSWINSZ, ws);
        }
    }

    @Override public InputStream output() { return output; }
    @Override public OutputStream input() { return input; }
    @Override public void resize(int cols, int rows) { setSize(master, cols, rows); }

    @Override public boolean isAlive() { return reap(WNOHANG) == null; }

    @Override public int waitFor() {
        Integer e = reap(0);
        return e == null ? -1 : e;
    }

    /** The exit code once the program has ended, or null while it runs. */
    private synchronized Integer reap(int options) {
        if (exit != null) return exit;
        try (Arena a = Arena.ofConfined()) {
            MemorySegment status = a.allocate(JAVA_INT);
            int r = (int) call(waitpid, pid, status, options);
            if (r != pid) return null;
            int s = status.get(JAVA_INT, 0);
            exit = (s & 0x7f) == 0 ? (s >> 8) & 0xff : 128 + (s & 0x7f);
            return exit;
        }
    }

    @Override public void close() {
        if (isAlive()) {
            call(kill, pid, SIGHUP);
            Thread.ofVirtual().start(() -> { // a program that ignores the hangup is stopped a moment later
                try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
                if (isAlive()) call(kill, pid, SIGKILL);
                reap(0);
            });
        }
        call(close, master);
    }

    private static Object call(MethodHandle h, Object... args) {
        try {
            return h.invokeWithArguments(args);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }
}
