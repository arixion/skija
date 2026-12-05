package dev.skui.widgets;

import dev.skui.core.RootPane;
import dev.skui.core.Skui;
import dev.skui.platform.Keys;
import dev.skui.platform.PlatformEvent.Mods;
import dev.skui.platform.PlatformEvent.MouseButton;
import dev.skui.widgets.markdown.MarkdownView;
import dev.skui.widgets.selection.SelectionArea;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SelectionTest {
    private static void drag(Harness h, float x0, float y0, float x1, float y1) {
        RootPane r = h.root();
        h.render();
        r.pointerMoved(x0, y0, 0);
        r.pointerButton(x0, y0, MouseButton.LEFT, true, 0);
        r.pointerMoved((x0 + x1) / 2, (y0 + y1) / 2, 0);
        r.pointerMoved(x1, y1, 0);
        r.pointerButton(x1, y1, MouseButton.LEFT, false, 0);
        h.render();
    }

    @Test
    void dragSelectsAcrossBlocksAndCtrlCCopies() {
        MarkdownView reply = new MarkdownView("First **bold** paragraph.\n\nSecond paragraph here.");
        MarkdownView prompt = new MarkdownView();
        prompt.setPlainText("A *plain* prompt\nwith two lines");
        Panel col = Panel.column(10, prompt, reply);
        SelectionArea area = new SelectionArea(col);
        try (Harness h = new Harness(area)) {
            // from the start of the prompt to the far bottom right: everything
            drag(h, prompt.rootX() + 1, prompt.rootY() + 3, area.rootX() + area.getWidth() - 2, reply.rootY() + reply.getHeight() - 2);
            assertEquals("A *plain* prompt\nwith two lines\nFirst bold paragraph.\nSecond paragraph here.", area.getSelectedText());
            assertTrue(area.isFocusOwner(), "the area takes the keyboard");
            h.ctrl('c');
            assertEquals(area.getSelectedText(), Skui.clipboard().getText());

            h.key(Keys.ESCAPE);
            assertFalse(area.hasSelection());
            h.ctrl('a');
            assertTrue(area.getSelectedText().startsWith("A *plain* prompt") && area.getSelectedText().endsWith("here."));
        }
    }

    @Test
    void doubleClickPicksAWordAndShiftArrowsExtend() {
        MarkdownView text = new MarkdownView("alpha beta gamma");
        SelectionArea area = new SelectionArea(Panel.column(0, text));
        try (Harness h = new Harness(area)) {
            float y = text.rootY() + text.getHeight() / 2;
            float xBeta = text.rootX() + dev.skui.render.Fonts.defaultFont().measureTextWidth("alpha be");
            RootPane r = h.root();
            r.pointerMoved(xBeta, y, 0);
            for (int i = 0; i < 2; i++) {
                r.pointerButton(xBeta, y, MouseButton.LEFT, true, 0);
                r.pointerButton(xBeta, y, MouseButton.LEFT, false, 0);
            }
            h.render();
            assertEquals("beta", area.getSelectedText());

            h.key(Keys.RIGHT, Mods.SHIFT);
            h.key(Keys.RIGHT, Mods.SHIFT);
            assertEquals("beta g", area.getSelectedText());
            h.key(Keys.END, Mods.SHIFT);
            assertEquals("beta gamma", area.getSelectedText());
            h.key(Keys.LEFT, Mods.SHIFT);
            assertEquals("beta gamm", area.getSelectedText());
        }
    }

    @Test
    void pressesOnButtonsAreLeftAlone() {
        MarkdownView text = new MarkdownView("some text");
        int[] clicks = {0};
        Button b = new Button("Go", () -> clicks[0]++);
        SelectionArea area = new SelectionArea(Panel.column(4, text, b));
        try (Harness h = new Harness(area)) {
            h.root().pointerMoved(text.rootX() + 2, text.rootY() + 5, 0);
            area.selectAll();
            h.click(b);
            assertEquals(1, clicks[0]);
            assertEquals("some text", area.getSelectedText(), "clicking a button keeps the selection");
        }
    }
}
