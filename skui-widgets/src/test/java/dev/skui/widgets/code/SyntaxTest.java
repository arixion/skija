package dev.skui.widgets.code;

import dev.skui.widgets.code.Syntax.Kind;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SyntaxTest {
    /** Each token's text with its kind, in order. */
    private static List<String> tokens(String code, String lang) {
        return Syntax.highlight(code, lang).stream().map(t -> t.kind() + ":" + code.substring(t.start(), t.end())).toList();
    }

    @Test
    void java() {
        assertEquals(List.of("ANNOTATION:@Override", "KEYWORD:public", "TYPE:String", "FUNCTION:greet", "TYPE:String",
                        "KEYWORD:return", "STRING:\"Hi, \\\"\"", "COMMENT:// done", "COMMENT:/* a\n b */", "TYPE:int",
                        "CONSTANT:MAX", "NUMBER:0x1F", "NUMBER:2.5e3f", "CONSTANT:null", "STRING:'x'"),
                tokens("@Override public String greet(String n) { return \"Hi, \\\"\" + n; } // done\n/* a\n b */ int MAX = 0x1F + 2.5e3f; x = null; c = 'x';", "java"));
    }

    @Test
    void pythonShellJsonYaml() {
        assertEquals(List.of("ANNOTATION:@cache", "KEYWORD:def", "FUNCTION:f", "KEYWORD:return", "STRING:\"\"\"doc\n\"\"\"", "COMMENT:# c", "CONSTANT:None"),
                tokens("@cache\ndef f(x):\n    return \"\"\"doc\n\"\"\" # c\nNone", "py"));
        assertEquals(List.of("KEYWORD:export", "STRING:\"$HOME/bin\"", "COMMENT:# path", "KEYWORD:if", "VARIABLE:$#", "NUMBER:0", "KEYWORD:then"),
                tokens("export PATH=\"$HOME/bin\" # path\nif [ $# -gt 0 ]; then echo a#b; fi", "bash").subList(0, 7));
        assertEquals(List.of("ATTRIBUTE:\"name\"", "STRING:\"bonsai\"", "ATTRIBUTE:\"n\"", "NUMBER:3", "CONSTANT:true"),
                tokens("{\"name\": \"bonsai\", \"n\": 3, \"ok\": true}", "json").stream().filter(s -> !s.contains("ok")).toList());
        assertEquals(List.of("ATTRIBUTE:server", "ATTRIBUTE:port", "NUMBER:8080", "ATTRIBUTE:debug", "CONSTANT:true", "COMMENT:# dev"),
                tokens("server:\n  port: 8080\n  debug: true # dev", "yaml"));
    }

    @Test
    void markupDiffAndUnknown() {
        assertEquals(List.of("TAG:a", "ATTRIBUTE:href", "STRING:\"x\"", "TAG:a", "COMMENT:<!-- c -->", "CONSTANT:&amp;"),
                tokens("<a href=\"x\">t</a><!-- c --> &amp;", "html"));
        assertEquals(List.of("META:@@ -1 +1 @@", "DELETED:-old", "INSERTED:+new"), tokens("@@ -1 +1 @@\n-old\n+new\n same", "diff"));
        assertTrue(Syntax.highlight("┌──┐ int x", "").isEmpty(), "no language, no colours (diagrams stay plain)");
        assertTrue(Syntax.highlight("x", "klingon").isEmpty());
        assertTrue(Syntax.supports("TypeScript") && Syntax.supports("{.java}") && Syntax.supports("language-rust"));
    }

    @Test
    void rustLifetimesAreNotStrings() {
        List<String> t = tokens("fn f<'a>(s: &'a str) -> Vec<u8> { println!(\"{}\", s); }", "rust");
        assertTrue(t.contains("KEYWORD:fn") && t.contains("TYPE:str") && t.contains("FUNCTION:println") && t.contains("STRING:\"{}\""), t.toString());
        assertTrue(t.stream().noneMatch(s -> s.startsWith("STRING:'")), t.toString());
    }

    @Test
    void languagesForFiles() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("src/Main.java", "java"); m.put("build.gradle", "gradle"); m.put("Dockerfile", "dockerfile");
        m.put("a/b/app.tsx", "tsx"); m.put(".env", "bash"); m.put("README", null); m.put("notes.txt", null);
        m.forEach((f, l) -> assertEquals(l, Syntax.languageForFile(f), f));
    }

    @Test
    void largeInputIsFast() {
        String code = "public int f(int x) { return x * 42; } // \"q\"\n".repeat(20_000);
        long t0 = System.nanoTime();
        assertFalse(Syntax.highlight(code, "java").isEmpty());
        assertTrue((System.nanoTime() - t0) / 1e9 < 2, "linear time");
    }
}
