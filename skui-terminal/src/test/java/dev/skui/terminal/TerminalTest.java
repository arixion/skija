package dev.skui.terminal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerminalTest {
    @Test
    void printsWrapsAndScrollsIntoHistory() {
        TerminalScreen s = new TerminalScreen(5, 2, r -> {});
        s.feed("abcdefg\r\nxy\r\nz");
        assertEquals(List.of("xy", "z"), s.lines());
        assertEquals("fg", s.row(-1).text());
        assertEquals("abcde", s.row(-2).text());
        assertTrue(s.row(-2).wrapped(), "abcde ran on into fg");
        assertEquals("abcdefg\nxy\nz", s.text(-2, 0, 1, 5));
    }

    @Test
    void cursorMovesErasesAndColours() {
        TerminalScreen s = new TerminalScreen(10, 3, r -> {});
        s.feed("hello\u001b[3D\u001b[KX\u001b[2;4H\u001b[1;31mR\u001b[0m\u001b[38;5;200mP\u001b[48;2;1;2;3mT");
        assertEquals(List.of("heX", "   RPT", ""), s.lines());
        TerminalScreen.Row r = s.row(1);
        assertEquals(1, r.fg(3));
        assertEquals(TerminalScreen.BOLD, r.attr(3));
        assertEquals(200, r.fg(4));
        assertEquals(TerminalScreen.TRUE_COLOR | 0x010203, r.bg(5));
        s.feed("\u001b[2J");
        assertEquals(List.of("", "", ""), s.lines());
    }

    @Test
    void fullScreenProgramsUseTheAlternateScreenAndRegions() {
        List<String> replies = new ArrayList<>();
        TerminalScreen s = new TerminalScreen(10, 4, replies::add);
        s.feed("shell$ ");
        s.feed("\u001b[?1049h\u001b[Hmenu\u001b[2;3r\u001b[2Ha\r\nb\r\nc");
        assertTrue(s.altScreen());
        assertEquals(List.of("menu", "b", "c", ""), s.lines(), "only rows 2-3 scrolled");
        s.feed("\u001b[?1049l");
        assertEquals("shell$", s.lines().getFirst(), "the shell's screen comes back");
        s.feed("\u001b[6n\u001b[c");
        assertEquals(List.of("\u001b[1;8R", "\u001b[?1;2c"), replies);
        s.feed("\u001b[?2004h\u001b[?1h\u001b]0;my title\u0007");
        assertTrue(s.bracketedPaste() && s.appCursorKeys());
        assertEquals("my title", s.title());
    }

    @Test
    void resizingKeepsTheCursorLineOnScreen() {
        TerminalScreen s = new TerminalScreen(10, 4, r -> {});
        s.feed("1\r\n2\r\n3\r\n4");
        s.resize(6, 2);
        assertEquals(List.of("3", "4"), s.lines());
        assertEquals("2", s.row(-1).text());
        assertEquals(1, s.cursorY());
    }

    @Test
    void windowsCommandLinesQuoteLikeMsvc() {
        assertEquals("a \"b c\" \"\" \"q\\\"x\" d\\ \"e f\\\\\"", WindowsPty.commandLine(List.of("a", "b c", "", "q\"x", "d\\", "e f\\")));
    }

    /** A real program in a real pseudo-terminal on this machine. */
    @Test
    void runsAProgramInARealTerminal(@TempDir Path dir) throws Exception {
        List<String> cmd = Pty.WINDOWS
                ? List.of("cmd.exe", "/c", "cd & echo hello from the pty& exit 3")
                : List.of("/bin/sh", "-c", "pwd; test -t 1 && echo hello from the pty; exit 3");
        try (Pty p = Pty.start(cmd, dir, Map.of(), 100, 20)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thread t = Thread.ofPlatform().daemon().start(() -> {
                try (InputStream in = p.output()) { in.transferTo(out); } catch (Exception ignored) {}
            });
            t.join(TimeUnit.SECONDS.toMillis(20));
            assertFalse(t.isAlive(), "output ends when the program does");
            assertEquals(3, p.waitFor());
            TerminalScreen s = new TerminalScreen(100, 20, r -> {});
            s.feed(out.toString(StandardCharsets.UTF_8));
            String shown = String.join("\n", s.lines());
            assertTrue(shown.contains("hello from the pty"), shown);
            assertTrue(shown.contains(dir.getFileName().toString()), "it ran in the folder: " + shown);
            assertFalse(p.isAlive());
        }
    }
}
