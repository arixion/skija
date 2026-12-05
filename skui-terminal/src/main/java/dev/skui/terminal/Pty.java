package dev.skui.terminal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A program running in a pseudo-terminal: it sees a real terminal (colours, line editing, full-screen programs),
 * and its output arrives here as the bytes a terminal would show. Windows uses ConPTY; Linux and macOS a POSIX pty.
 */
public interface Pty extends AutoCloseable {
    /** What the program writes (UTF-8, with terminal escape sequences). Ends when the program has exited. */
    InputStream output();

    /** What the program reads: keystrokes and pasted text. */
    OutputStream input();

    /** Tells the program the terminal's new size. */
    void resize(int cols, int rows);

    boolean isAlive();

    /** Waits for the program to end and returns its exit code. */
    int waitFor() throws InterruptedException;

    /** Ends the program if it is still running and releases the terminal. */
    @Override void close();

    boolean WINDOWS = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");

    /**
     * Starts {@code command} in a new pseudo-terminal of the given size.
     *
     * @param env variables to add to (or override in) this process's environment
     */
    static Pty start(List<String> command, Path dir, Map<String, String> env, int cols, int rows) throws IOException {
        if (command.isEmpty()) throw new IllegalArgumentException("No command");
        return WINDOWS ? WindowsPty.start(command, dir, env, cols, rows) : PosixPty.start(command, dir, env, cols, rows);
    }

    /** The user's shell: PowerShell (7 if installed) on Windows, {@code $SHELL} (or /bin/sh) elsewhere. */
    static List<String> defaultShell() {
        if (WINDOWS) return List.of(onPath("pwsh.exe") ? "pwsh.exe" : "powershell.exe", "-NoLogo");
        String sh = System.getenv("SHELL");
        return List.of(sh != null && !sh.isBlank() ? sh : "/bin/sh");
    }

    private static boolean onPath(String exe) {
        String path = System.getenv("PATH");
        if (path == null) return false;
        for (String d : path.split(java.io.File.pathSeparator)) {
            if (!d.isBlank() && Files.isRegularFile(Path.of(d.strip(), exe))) return true;
        }
        return false;
    }
}
