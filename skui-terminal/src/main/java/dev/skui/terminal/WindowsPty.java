package dev.skui.terminal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/** A pseudo-terminal on Windows 10 1809+ through ConPTY ({@code CreatePseudoConsole}). */
final class WindowsPty implements Pty {
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup K32 = SymbolLookup.libraryLookup("kernel32", Arena.global());

    private static MethodHandle fn(String name, FunctionDescriptor d) {
        return LINKER.downcallHandle(K32.find(name).orElseThrow(() -> new UnsatisfiedLinkError(name)), d);
    }

    private static final MethodHandle CreatePipe = fn("CreatePipe", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_INT));
    // COORD {SHORT X, Y} is passed by value: on x64 that is one 32-bit integer, X in the low half
    private static final MethodHandle CreatePseudoConsole = fn("CreatePseudoConsole", FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS));
    private static final MethodHandle ResizePseudoConsole = fn("ResizePseudoConsole", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
    private static final MethodHandle ClosePseudoConsole = fn("ClosePseudoConsole", FunctionDescriptor.ofVoid(ADDRESS));
    private static final MethodHandle InitializeProcThreadAttributeList = fn("InitializeProcThreadAttributeList", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS));
    private static final MethodHandle UpdateProcThreadAttribute = fn("UpdateProcThreadAttribute", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_LONG, ADDRESS, JAVA_LONG, ADDRESS, ADDRESS));
    private static final MethodHandle DeleteProcThreadAttributeList = fn("DeleteProcThreadAttributeList", FunctionDescriptor.ofVoid(ADDRESS));
    private static final MethodHandle CreateProcessW = fn("CreateProcessW", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS));
    private static final MethodHandle ReadFile = fn("ReadFile", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS));
    private static final MethodHandle WriteFile = fn("WriteFile", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS));
    private static final MethodHandle CloseHandle = fn("CloseHandle", FunctionDescriptor.of(JAVA_INT, ADDRESS));
    private static final MethodHandle WaitForSingleObject = fn("WaitForSingleObject", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
    private static final MethodHandle GetExitCodeProcess = fn("GetExitCodeProcess", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
    private static final MethodHandle TerminateProcess = fn("TerminateProcess", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));

    private static final long PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE = 0x00020016L;
    private static final int EXTENDED_STARTUPINFO_PRESENT = 0x00080000, CREATE_UNICODE_ENVIRONMENT = 0x00000400;
    private static final int STARTF_USESTDHANDLES = 0x100, INFINITE = -1, STILL_ACTIVE = 259;

    private final MemorySegment pc, process, toProgram, fromProgram;
    private final InputStream output;
    private final OutputStream input;
    private volatile boolean consoleClosed;

    private WindowsPty(MemorySegment pc, MemorySegment process, MemorySegment toProgram, MemorySegment fromProgram) {
        this.pc = pc;
        this.process = process;
        this.toProgram = toProgram;
        this.fromProgram = fromProgram;
        output = new InputStream() {
            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override public int read(byte[] b, int off, int len) {
                if (len == 0) return 0;
                try (Arena a = Arena.ofConfined()) {
                    MemorySegment buf = a.allocate(len), n = a.allocate(JAVA_INT);
                    boolean ok = (int) call(ReadFile, fromProgram, buf, len, n, MemorySegment.NULL) != 0;
                    int got = n.get(JAVA_INT, 0);
                    if (!ok || got == 0) return -1; // the console was closed: the program is gone
                    MemorySegment.copy(buf, java.lang.foreign.ValueLayout.JAVA_BYTE, 0, b, off, got);
                    return got;
                }
            }
        };
        input = new OutputStream() {
            @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }

            @Override public void write(byte[] b, int off, int len) throws IOException {
                try (Arena a = Arena.ofConfined()) {
                    MemorySegment buf = a.allocate(Math.max(1, len)), n = a.allocate(JAVA_INT);
                    MemorySegment.copy(b, off, buf, java.lang.foreign.ValueLayout.JAVA_BYTE, 0, len);
                    int done = 0;
                    while (done < len) {
                        if ((int) call(WriteFile, toProgram, buf.asSlice(done), len - done, n, MemorySegment.NULL) == 0) throw new IOException("The terminal is closed");
                        done += n.get(JAVA_INT, 0);
                    }
                }
            }
        };
        // when the program ends, close the console: that flushes its last output and ends the output stream
        Thread waiter = new Thread(() -> {
            call(WaitForSingleObject, process, INFINITE);
            closeConsole();
        }, "pty-wait");
        waiter.setDaemon(true);
        waiter.start();
    }

    static WindowsPty start(List<String> command, Path dir, Map<String, String> env, int cols, int rows) throws IOException {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment inRead = a.allocate(ADDRESS), inWrite = a.allocate(ADDRESS), outRead = a.allocate(ADDRESS), outWrite = a.allocate(ADDRESS);
            if ((int) call(CreatePipe, inRead, inWrite, MemorySegment.NULL, 0) == 0
                    || (int) call(CreatePipe, outRead, outWrite, MemorySegment.NULL, 0) == 0) throw new IOException("CreatePipe failed");
            MemorySegment pcOut = a.allocate(ADDRESS);
            int hr = (int) call(CreatePseudoConsole, coord(cols, rows), inRead.get(ADDRESS, 0), outWrite.get(ADDRESS, 0), 0, pcOut);
            // the console holds its own ends now
            call(CloseHandle, inRead.get(ADDRESS, 0));
            call(CloseHandle, outWrite.get(ADDRESS, 0));
            if (hr != 0) throw new IOException("CreatePseudoConsole failed (0x" + Integer.toHexString(hr) + "); ConPTY needs Windows 10 1809 or later");
            MemorySegment pc = pcOut.get(ADDRESS, 0);

            MemorySegment size = a.allocate(JAVA_LONG);
            call(InitializeProcThreadAttributeList, MemorySegment.NULL, 1, 0, size);
            MemorySegment attrs = a.allocate(size.get(JAVA_LONG, 0), 8);
            if ((int) call(InitializeProcThreadAttributeList, attrs, 1, 0, size) == 0
                    || (int) call(UpdateProcThreadAttribute, attrs, 0, PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE, pc, 8L, MemorySegment.NULL, MemorySegment.NULL) == 0) {
                call(ClosePseudoConsole, pc);
                throw new IOException("Could not attach the pseudo console");
            }
            // STARTUPINFOEXW (x64): STARTUPINFOW (104 bytes) then the attribute list pointer
            MemorySegment si = a.allocate(112, 8);
            si.set(JAVA_INT, 0, 112);
            si.set(JAVA_INT, 60, STARTF_USESTDHANDLES); // with no std handles, so the console's are used even if ours are redirected
            si.set(ADDRESS, 104, attrs);
            MemorySegment pi = a.allocate(24, 8);
            MemorySegment cmd = a.allocateFrom(commandLine(command) + "\0", java.nio.charset.StandardCharsets.UTF_16LE);
            MemorySegment cwd = dir != null ? a.allocateFrom(dir.toAbsolutePath() + "\0", java.nio.charset.StandardCharsets.UTF_16LE) : MemorySegment.NULL;
            MemorySegment envBlock = env.isEmpty() ? MemorySegment.NULL : a.allocateFrom(environmentBlock(env), java.nio.charset.StandardCharsets.UTF_16LE);
            boolean ok = (int) call(CreateProcessW, MemorySegment.NULL, cmd, MemorySegment.NULL, MemorySegment.NULL, 0,
                    EXTENDED_STARTUPINFO_PRESENT | CREATE_UNICODE_ENVIRONMENT, envBlock, cwd, si, pi) != 0;
            call(DeleteProcThreadAttributeList, attrs);
            if (!ok) {
                call(ClosePseudoConsole, pc);
                call(CloseHandle, inWrite.get(ADDRESS, 0));
                call(CloseHandle, outRead.get(ADDRESS, 0));
                throw new IOException("Could not start " + command.getFirst());
            }
            call(CloseHandle, pi.get(ADDRESS, 8)); // the thread handle isn't needed
            return new WindowsPty(pc, pi.get(ADDRESS, 0), inWrite.get(ADDRESS, 0), outRead.get(ADDRESS, 0));
        }
    }

    private static int coord(int cols, int rows) {
        return (Math.clamp(cols, 1, 32767) & 0xffff) | (Math.clamp(rows, 1, 32767) << 16);
    }

    /** Joins arguments the way Windows programs split them (MSVC rules). */
    static String commandLine(List<String> args) {
        StringBuilder sb = new StringBuilder();
        for (String arg : args) {
            if (!sb.isEmpty()) sb.append(' ');
            if (!arg.isEmpty() && arg.chars().noneMatch(c -> c == ' ' || c == '\t' || c == '"')) { sb.append(arg); continue; }
            sb.append('"');
            int slashes = 0;
            for (char c : arg.toCharArray()) {
                if (c == '\\') { slashes++; continue; }
                if (c == '"') sb.append("\\".repeat(slashes * 2 + 1)).append('"');
                else sb.append("\\".repeat(slashes)).append(c);
                slashes = 0;
            }
            sb.append("\\".repeat(slashes * 2)).append('"');
        }
        return sb.toString();
    }

    private static String environmentBlock(Map<String, String> extra) {
        TreeMap<String, String> all = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        all.putAll(System.getenv());
        all.putAll(extra);
        StringBuilder sb = new StringBuilder();
        all.forEach((k, v) -> sb.append(k).append('=').append(v).append('\0'));
        return sb.append('\0').toString();
    }

    private int readExitCode() {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment c = a.allocate(JAVA_INT);
            return (int) call(GetExitCodeProcess, process, c) != 0 ? c.get(JAVA_INT, 0) : -1;
        }
    }

    private synchronized void closeConsole() {
        if (consoleClosed) return;
        consoleClosed = true;
        call(ClosePseudoConsole, pc);
    }

    @Override public InputStream output() { return output; }
    @Override public OutputStream input() { return input; }

    @Override public void resize(int cols, int rows) {
        if (!consoleClosed) call(ResizePseudoConsole, pc, coord(cols, rows));
    }

    @Override public boolean isAlive() { return readExitCode() == STILL_ACTIVE; }

    @Override public int waitFor() {
        call(WaitForSingleObject, process, INFINITE);
        return readExitCode();
    }

    @Override public void close() {
        if (isAlive()) {
            call(TerminateProcess, process, 1);
            call(WaitForSingleObject, process, 2000); // ended for real (its folder can be deleted) before we return
        }
        closeConsole();
    }

    private static Object call(MethodHandle h, Object... args) {
        try {
            return h.invokeWithArguments(args);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }
}
