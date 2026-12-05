package dev.skui.widgets;

import dev.skui.platform.Keys;
import dev.skui.platform.PlatformEvent.Mods;
import dev.skui.widgets.code.CodeEditor;
import dev.skui.widgets.code.FindBar;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CodeEditorTest {
    @Test
    void indentsKeepsIndentAndUndoes() {
        CodeEditor ed = new CodeEditor().language("java");
        try (Harness h = new Harness(ed.scrollable())) {
            h.click(ed);
            h.type("class A {");
            h.key(Keys.ENTER);
            h.key(Keys.TAB);
            h.type("int x;");
            h.key(Keys.ENTER);
            h.type("int y;");
            assertEquals("class A {\n    int x;\n    int y;", ed.getText(), "Enter keeps the line's indent");
            ed.select(10, ed.getText().length());
            h.key(Keys.TAB, Mods.SHIFT);
            assertEquals("class A {\nint x;\nint y;", ed.getText(), "Shift+Tab outdents the selected lines");
            h.key(Keys.TAB);
            assertEquals("class A {\n    int x;\n    int y;", ed.getText(), "Tab indents them back");
            h.ctrl('z');
            assertEquals("class A {\nint x;\nint y;", ed.getText());
        }
    }

    @Test
    void findsAndReplaces() {
        CodeEditor ed = new CodeEditor();
        ed.setText("foo Foo foo");
        FindBar bar = new FindBar(ed);
        try (Harness h = new Harness(Panel.column(0, bar, ed.scrollable()))) {
            h.click(ed);
            bar.open();
            assertTrue(bar.find.isFocusOwner());
            h.type("foo");
            assertEquals(3, ed.matchCount(), "ignores case by default");
            bar.matchCase.setSelected(true);
            h.render();
            assertEquals(2, ed.matchCount());
            assertTrue(ed.find(true));
            int first = ed.getSelectionStart();
            ed.find(true);
            assertNotEquals(first, ed.getSelectionStart(), "next match");
            ed.find(true);
            assertEquals(first, ed.getSelectionStart(), "wraps around");
            bar.replace.setText("bar");
            assertEquals(2, ed.replaceAll("bar"));
            assertEquals("bar Foo bar", ed.getText());
            h.click(ed);
            h.ctrl('z');
            assertEquals("foo Foo foo", ed.getText(), "replace all is one undo step");
            h.click(bar.find);
            h.key(Keys.ESCAPE);
            assertFalse(bar.isVisible());
            assertEquals(0, ed.matchCount(), "search cleared");
        }
    }
}
