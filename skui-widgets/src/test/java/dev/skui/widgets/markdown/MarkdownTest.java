package dev.skui.widgets.markdown;

import dev.skui.widgets.markdown.Markdown.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MarkdownTest {
    private static Span t(String s) { return new Span(s, 0, null); }

    private static Span s(String s, int style) { return new Span(s, style, null); }

    @Test
    void inlineStyles() {
        assertEquals(List.of(t("a "), s("bold", Span.BOLD), t(" and "), s("it", Span.ITALIC), t(" and "), s("x", Span.CODE),
                t(" "), s("gone", Span.STRIKE)), Markdown.inline("a **bold** and *it* and `x` ~~gone~~"));
        assertEquals(List.of(s("both", Span.BOLD | Span.ITALIC)), Markdown.inline("***both***"));
        assertEquals(List.of(s("out ", Span.BOLD), s("in", Span.BOLD | Span.ITALIC), s(" out", Span.BOLD)), Markdown.inline("**out *in* out**"));
        assertEquals(List.of(t("snake_case_name and 2 * 3 * 4")), Markdown.inline("snake_case_name and 2 * 3 * 4"));
        assertEquals(List.of(t("*not* `code`")), Markdown.inline("\\*not\\* \\`code\\`"));
        assertEquals(List.of(s("a ` b", Span.CODE)), Markdown.inline("`` a ` b ``"));
        assertEquals(List.of(s("**x**", Span.CODE)), Markdown.inline("`**x**`"));
        assertEquals(List.of(t("unclosed **bold")), Markdown.inline("unclosed **bold"));
    }

    @Test
    void links() {
        assertEquals(List.of(t("see "), new Span("docs", 0, "https://x.dev/a"), t(".")), Markdown.inline("see [docs](https://x.dev/a \"Docs\")."));
        assertEquals(List.of(new Span("bold link", Span.BOLD, "u")), Markdown.inline("[**bold link**](u)"));
        assertEquals(List.of(t("go "), new Span("https://a.b/c_(d)", 0, "https://a.b/c_(d)"), t(", ok")), Markdown.inline("go https://a.b/c_(d), ok"));
        assertEquals(List.of(new Span("https://a.b", 0, "https://a.b")), Markdown.inline("<https://a.b>"));
    }

    @Test
    void blocks() {
        List<Block> b = Markdown.parse("""
                # Title

                Some text
                on two lines. \s
                Hard break.

                ## Sub ##
                ---
                > quoted
                lazy

                Setext
                ===
                """);
        assertEquals(List.of(
                new Heading(1, List.of(t("Title"))),
                new Paragraph(List.of(t("Some text on two lines.\nHard break."))),
                new Heading(2, List.of(t("Sub"))),
                new Rule(),
                new Quote(List.of(new Paragraph(List.of(t("quoted lazy"))))),
                new Heading(1, List.of(t("Setext")))), b);
    }

    @Test
    void codeFences() {
        List<Block> b = Markdown.parse("Run:\n```bash\n./gradlew run\n  indented\n```\nafter\n~~~\nstill streaming");
        assertEquals(List.of(new Paragraph(List.of(t("Run:"))), new Code("bash", "./gradlew run\n  indented"),
                new Paragraph(List.of(t("after"))), new Code("", "still streaming")), b);
    }

    @Test
    void listsNestAndContinue() {
        List<Block> b = Markdown.parse("""
                1. First **item**
                   continued
                2. Second
                   - nested a
                   - nested b

                3. Third

                - other list
                * different bullet
                """);
        assertEquals(3, b.size());
        var ol = (ListBlock) b.get(0);
        assertTrue(ol.ordered());
        assertEquals(1, ol.start());
        assertEquals(3, ol.items().size());
        assertEquals(List.of(new Paragraph(List.of(t("First "), s("item", Span.BOLD), t(" continued")))), ol.items().get(0));
        var second = ol.items().get(1);
        assertEquals(new Paragraph(List.of(t("Second"))), second.get(0));
        assertEquals(new ListBlock(false, 1, List.of(List.of(new Paragraph(List.of(t("nested a")))), List.of(new Paragraph(List.of(t("nested b")))))),
                second.get(1));
        assertEquals(new ListBlock(false, 1, List.of(List.of(new Paragraph(List.of(t("other list")))))), b.get(1));
        assertEquals(new ListBlock(false, 1, List.of(List.of(new Paragraph(List.of(t("different bullet")))))), b.get(2));
        assertEquals(5, ((ListBlock) Markdown.parse("5) five\n6) six").getFirst()).start());
    }

    @Test
    void plainTextDropsSyntaxAndCode() {
        assertEquals("Setup.\n\nUse **no** stars here: see docs.\n\nOne.\nTwo!",
                Markdown.plainText(Markdown.parse("# Setup\n\nUse \\*\\*no\\*\\* stars *here*: see [docs](http://x).\n\n```\ncode\n```\n- One\n- Two!")));
    }

    @Test
    void tables() {
        var tb = (Table) Markdown.parse("""
                | Name | Size | Note |
                |:-----|-----:|:----:|
                | `a`  | 10   | x \\| y |
                | b    |
                """).getFirst();
        assertEquals(List.of(List.of(t("Name")), List.of(t("Size")), List.of(t("Note"))), tb.header());
        assertEquals(List.of(Align.LEFT, Align.RIGHT, Align.CENTER), tb.align());
        assertEquals(List.of(List.of(s("a", Span.CODE)), List.of(t("10")), List.of(t("x | y"))), tb.rows().get(0));
        assertEquals(List.of(List.of(t("b")), List.of(), List.of()), tb.rows().get(1), "short rows are padded");
    }

    @Test
    void codeBlocksDoNotWrapAndScrollSideways() {
        String row = "│ ████ RADIATION SHIELDING WATER TANK (2m depth, 30% of total mass) ████ │";
        var view = new MarkdownView();
        view.setMarkdown("```\n┌" + "─".repeat(70) + "┐\n" + row + "\n" + row + "\n```");
        var block = (MarkdownView.CodeBlock) findCode(view);
        float tall = block.heightForWidth(2000), narrow = block.heightForWidth(300);
        assertEquals(tall, narrow, 0.5f, "three lines at any width: nothing wraps");
        assertTrue(MarkdownView.Text.drawsBoxes(row));

        block.setBounds(0, 0, 300, narrow);
        block.doLayout();
        block.dispatchScrollForTest(new dev.skui.core.event.ScrollEvent(10, 10, 0, 20, dev.skui.platform.PlatformEvent.Mods.SHIFT));
        assertTrue(block.scrollX() > 0, "Shift+wheel scrolls sideways");
        var plain = new dev.skui.core.event.ScrollEvent(10, 10, 0, 20, 0);
        block.dispatchScrollForTest(plain);
        assertFalse(plain.isConsumed(), "a plain wheel scrolls the page, not the block");
        block.dispatchScrollForTest(new dev.skui.core.event.ScrollEvent(10, 10, 100_000, 0, 0));
        assertEquals(block.getPreferredSize().width() - 300, block.scrollX(), 1f, "stops at the end");
    }

    @Test
    void textOffsetsAreJavaStringIndicesEvenAfterNonAsciiAndEmoji() {
        var view = new MarkdownView();
        String t = "≈ café 👍 done — ok";
        view.setPlainText(t);
        view.setBounds(0, 0, 800, view.heightForWidth(800));
        view.doLayout();
        var text = (MarkdownView.Text) view.getComponent(0);
        text.setBounds(0, 0, 800, text.heightForWidth(800));
        assertEquals(t, text.selectableText());
        float h = text.getHeight() / 2;
        for (int off : new int[]{0, 2, 6, 9, 10, 15, t.length()}) {
            assertEquals(off, text.offsetAt(text.caretX(off) + 0.5f, h), "offset " + off);
        }
        assertArrayEquals(new int[]{10, 14}, text.wordAt(11), "\"done\" after the emoji");
        assertArrayEquals(new int[]{0, t.length()}, text.lineAt(5));
    }

    private static dev.skui.core.Component findCode(dev.skui.core.Container c) {
        for (var k : c.getComponents()) {
            if (k instanceof MarkdownView.CodeBlock) return k;
            if (k instanceof dev.skui.core.Container cc) { var f = findCode(cc); if (f != null) return f; }
        }
        return null;
    }
}
