package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Dialog;
import dev.skui.core.Popup;
import dev.skui.core.window.FrameWindow;
import dev.skui.platform.Insets;
import dev.skui.platform.Keys;
import dev.skui.platform.PlatformEvent.Mods;
import dev.skui.platform.headless.HeadlessWindow;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WidgetsTest {

    @Test
    void buttonClickFiresActionUnlessDisabled() {
        int[] clicks = {0};
        Button b = new Button("Go", () -> clicks[0]++);
        Button off = new Button("Off", () -> clicks[0] += 100);
        off.setEnabled(false);
        try (Harness h = new Harness(Panel.row(8, b, off))) {
            h.click(b);
            h.click(off);
            assertEquals(1, clicks[0]);
            h.tab();
            assertTrue(b.isFocusOwner());
            h.key(Keys.SPACE);
            assertEquals(2, clicks[0], "Space activates the focused button");
        }
    }

    @Test
    void checkBoxRadioAndSwitchToggle() {
        CheckBox cb = new CheckBox("c");
        ButtonGroup g = new ButtonGroup();
        RadioButton r1 = new RadioButton("1", g), r2 = new RadioButton("2", g);
        Switch sw = new Switch("s");
        try (Harness h = new Harness(Panel.column(4, cb, r1, r2, sw))) {
            h.click(cb);
            assertTrue(cb.isSelected());
            h.click(r1);
            h.click(r2);
            assertFalse(r1.isSelected());
            assertTrue(r2.isSelected());
            assertSame(r2, g.getSelection());
            h.key(Keys.UP);
            assertTrue(r1.isSelected(), "arrow keys move within the radio group");
            h.click(sw);
            assertTrue(sw.isSelected());
        }
    }

    @Test
    void tabTraversalFollowsTreeOrderAndSkipsDisabled() {
        TextField a = new TextField(), c = new TextField();
        Button b = new Button("b");
        b.setEnabled(false);
        Label label = new Label("not focusable");
        try (Harness h = new Harness(Panel.column(4, a, label, b, c))) {
            h.tab();
            assertTrue(a.isFocusOwner());
            h.tab();
            assertTrue(c.isFocusOwner());
            h.key(Keys.TAB, Mods.SHIFT);
            assertTrue(a.isFocusOwner());
        }
    }

    @Test
    void textEditingSelectionUndoAndClipboard() {
        TextField f = new TextField();
        List<String> changes = new ArrayList<>();
        f.onChange(changes::add);
        try (Harness h = new Harness(Panel.column(4, f))) {
            h.click(f);
            h.type("hello world");
            assertEquals("hello world", f.getText());
            h.key(Keys.BACKSPACE, Mods.CTRL);
            assertEquals("hello ", f.getText());
            h.ctrl('z');
            assertEquals("hello world", f.getText());
            h.ctrl('y');
            assertEquals("hello ", f.getText());
            h.key(Keys.HOME);
            h.key(Keys.END, Mods.SHIFT);
            assertEquals("hello ", f.getSelectedText());
            h.ctrl('c');
            h.key(Keys.END);
            h.ctrl('v');
            assertEquals("hello hello ", f.getText());
            h.ctrl('a');
            h.type("X");
            assertEquals("X", f.getText());
            assertFalse(changes.isEmpty());
        }
    }

    @Test
    void tabsThatDontFitScrollAndAreListedUnderAMoreButton() {
        TabbedPane tabs = new TabbedPane();
        for (int i = 0; i < 12; i++) tabs.addTab("Document " + i, new Panel());
        try (Harness h = new Harness(tabs)) {
            Component strip = tabs.getComponents().stream().filter(c -> !(c instanceof Panel)).findFirst().orElseThrow();
            float y = strip.getHeight() / 2;
            h.click(strip, 40, y, 0);
            assertEquals(0, tabs.getSelectedIndex());

            tabs.select(11);
            h.render();
            h.click(strip, strip.getWidth() - 40, y, 0);
            assertEquals(11, tabs.getSelectedIndex(), "the selected tab is scrolled into view, at the end");

            h.root().scroll(strip.rootX() + 40, strip.rootY() + y, 0, -10_000, 0);
            h.render();
            h.click(strip, 40, y, 0);
            assertEquals(0, tabs.getSelectedIndex(), "the wheel scrolls back to the first tab");

            h.click(strip, strip.getWidth() - 14, y, 0);
            dev.skui.core.Container menu = (dev.skui.core.Container) h.root().getPopups().getLast().content();
            List<MenuItem> items = menu.getComponents().stream().filter(c -> c instanceof MenuItem).map(c -> (MenuItem) c).toList();
            assertEquals(12, items.size(), "⌄ lists every tab");
            h.click(items.get(7));
            assertEquals(7, tabs.getSelectedIndex());
        }
    }

    @Test
    void splitDividersShowTheirDirectionOfResize() {
        SplitPane sideBySide = new SplitPane(Orientation.HORIZONTAL, new Panel(), new Panel());
        SplitPane stacked = new SplitPane(Orientation.VERTICAL, new Panel(), new Panel());
        java.util.function.Function<SplitPane, dev.skui.platform.CursorShape> cursor = s -> s.getComponents().stream()
                .filter(c -> !(c instanceof Panel)).findFirst().orElseThrow().getCursor();
        assertEquals(dev.skui.platform.CursorShape.RESIZE_COL, cursor.apply(sideBySide), "a vertical divider: ↔");
        assertEquals(dev.skui.platform.CursorShape.RESIZE_ROW, cursor.apply(stacked), "a horizontal divider: ↕");
    }

    @Test
    void textAreaLinesAndPasswordMasking() {
        TextArea area = new TextArea();
        PasswordField pw = new PasswordField();
        try (Harness h = new Harness(Panel.column(4, area.scrollable(), pw))) {
            h.click(area);
            h.type("one");
            h.key(Keys.ENTER);
            h.type("two");
            h.key(Keys.UP);
            h.key(Keys.END);
            h.type("!");
            assertEquals("one!\ntwo", area.getText());
            h.click(pw);
            h.type("secret");
            h.ctrl('a');
            h.ctrl('c');
            assertNotEquals("secret", h.platform.clipboard().getText(), "password fields refuse to copy");
            assertEquals("secret", new String(pw.getPassword()));
        }
    }

    @Test
    void spinnerClampsAndSteps() {
        Spinner s = new Spinner(0, 10, 9, 1);
        try (Harness h = new Harness(Panel.column(4, s))) {
            h.click(s, 10, s.getHeight() / 2, 0);
            h.key(Keys.UP);
            h.key(Keys.UP);
            assertEquals(10, s.getValue());
            h.ctrl('a');
            h.type("3");
            h.key(Keys.ENTER);
            assertEquals(3, s.getValue());
        }
    }

    @Test
    void comboBoxKeyboardAndPopup() {
        ComboBox<String> combo = new ComboBox<>("a", "b", "c");
        List<String> picked = new ArrayList<>();
        combo.onSelect(picked::add);
        try (Harness h = new Harness(Panel.column(4, combo))) {
            h.tab();
            h.key(Keys.DOWN);
            assertEquals("b", combo.getSelectedItem());
            h.key(Keys.SPACE);
            assertTrue(combo.isPopupOpen());
            h.key(Keys.DOWN);
            h.key(Keys.ENTER);
            assertFalse(combo.isPopupOpen());
            assertEquals("c", combo.getSelectedItem());
            assertEquals(List.of("b", "c"), picked);
        }
    }

    @Test
    void menuAcceleratorsAndKeyboardNavigation() {
        List<String> log = new ArrayList<>();
        MenuBar bar = new MenuBar();
        Menu file = bar.add("File");
        file.add(new MenuItem("New", () -> log.add("new")).accelerator("Ctrl+N"));
        file.add(new MenuItem("Open", () -> log.add("open")));
        try (Harness h = new Harness(Panel.column(4, new TextField()))) {
            h.frame.setMenuBar(bar);
            h.render();
            h.key('n', Mods.CTRL);
            assertEquals(List.of("new"), log);
            h.click(file);
            assertTrue(file.isOpen());
            h.key(Keys.DOWN);
            h.key(Keys.DOWN);
            h.key(Keys.ENTER);
            assertEquals(List.of("new", "open"), log);
            assertFalse(file.isOpen());
            assertTrue(h.root().getPopups().isEmpty());
            h.key(Keys.F10);
            assertTrue(file.isOpen());
            h.key(Keys.ESCAPE);
            assertFalse(file.isOpen());
        }
    }

    @Test
    void clickOutsideClosesPopup() {
        Button other = new Button("x");
        PopupMenu pm = new PopupMenu();
        pm.add("Item", () -> {});
        try (Harness h = new Harness(Panel.column(4, other))) {
            pm.show(other, 0, 0);
            h.render();
            assertEquals(1, h.root().getPopups().size());
            h.click(other, other.getWidth() - 2, other.getHeight() - 2, 0);
            assertTrue(h.root().getPopups().isEmpty());
        }
    }

    record Row(String name, int n) {}

    @Test
    void tableSortsAndSelects() {
        Table<Row> t = new Table<>(List.of(new Row("b", 2), new Row("a", 3), new Row("c", 1)));
        Table.Column<Row> name = t.addColumn("Name", Row::name);
        Table.Column<Row> num = t.addColumn("N", Row::n);
        try (Harness h = new Harness(Panel.column(4, t))) {
            t.sortBy(name, true);
            t.requestFocus(true);
            h.key(Keys.HOME);
            assertEquals("a", t.getSelectedRow().name());
            t.sortBy(num, false);
            assertEquals("a", t.getSelectedRow().name(), "selection follows the row across sorting");
            h.key(Keys.HOME);
            assertEquals(3, t.getSelectedRow().n());
            h.key(Keys.END, Mods.SHIFT);
            assertEquals(3, t.getSelectedRows().size());
        }
    }

    @Test
    void treeExpandsLazilyWithKeyboard() {
        int[] loads = {0};
        TreeNode<Integer> root = TreeNode.lazy(1, v -> { loads[0]++; return v < 3 ? List.of(v + 1) : List.of(); }, v -> v == 3);
        Tree<Integer> tree = new Tree<>(root);
        try (Harness h = new Harness(Panel.column(4, tree.scrollable()))) {
            assertEquals(1, loads[0], "the root expands on construction");
            tree.requestFocus(true);
            h.key(Keys.HOME);
            h.key(Keys.DOWN);
            assertEquals(2, tree.getSelectedNode().value());
            h.key(Keys.RIGHT);
            h.key(Keys.RIGHT);
            assertEquals(3, tree.getSelectedNode().value());
            assertTrue(tree.getSelectedNode().isLeaf());
            h.key(Keys.LEFT);
            assertEquals(2, tree.getSelectedNode().value());
        }
    }

    @Test
    void modalDialogBlocksOwnerUntilClosed() {
        int[] clicks = {0};
        Button b = new Button("b", () -> clicks[0]++);
        try (Harness h = new Harness(Panel.column(4, b))) {
            Dialog d = new Dialog(h.frame, "modal", true);
            d.setContent(new Label("hi"));
            d.pack();
            d.show();
            h.click(b);
            assertEquals(0, clicks[0]);
            assertTrue(h.root().isBlocked());
            d.close();
            h.click(b);
            assertEquals(1, clicks[0]);
        }
    }

    @Test
    void primaryButtonWithoutInitialAction() {
        int[] n = {0};
        Button ok = Button.primary("OK", null);
        ok.onAction(() -> n[0]++);
        try (Harness h = new Harness(Panel.column(4, ok))) {
            h.click(ok);
            assertEquals(1, n[0]);
        }
    }

    @Test
    void wrappedLabelHeightFollowsWidth() {
        Label l = new Label("one two three four five six seven eight nine ten eleven twelve").wrap(true);
        Panel col = Panel.column(0, l);
        float narrow = col.heightForWidth(80), wide = col.heightForWidth(2000);
        assertTrue(narrow > wide * 3, "narrow column wraps onto more lines: " + narrow + " vs " + wide);
        try (Harness h = new Harness(new ScrollPane(col).trackWidth(true))) {
            assertEquals(l.heightForWidth(l.getWidth()), l.getHeight(), 0.01);
        }
    }

    @Test
    void textAreaSoftWrapAndSubmitOnEnter() {
        TextArea area = new TextArea().wrap(true);
        area.setSubmitOnEnter(true);
        List<String> sent = new ArrayList<>();
        area.onAction(() -> { sent.add(area.getText()); area.setText(""); });
        ScrollPane sp = area.scrollable();
        sp.setPreferredSize(120, 200);
        try (Harness h = new Harness(Panel.row(0, sp))) {
            h.click(area);
            h.type("alpha beta gamma delta epsilon zeta eta theta");
            assertTrue(area.lineStarts().length > 2, "long line soft-wraps");
            h.key(Keys.ENTER, Mods.SHIFT);
            h.type("x");
            assertEquals(List.of(), sent);
            h.key(Keys.ENTER);
            assertEquals(List.of("alpha beta gamma delta epsilon zeta eta theta\nx"), sent);
            assertEquals("", area.getText());
        }
    }

    @Test
    void tooltipAppearsAfterDelay() {
        Button b = new Button("tip");
        b.setTooltip("Helpful");
        try (Harness h = new Harness(Panel.column(4, b))) {
            h.render();
            h.root().pointerMoved(b.rootX() + 5, b.rootY() + 5, 0);
            assertTrue(h.root().getPopups().isEmpty());
            h.platform.advance(1000);
            List<Popup> ps = h.root().getPopups();
            assertEquals(1, ps.size());
            h.root().pointerExited();
            assertTrue(h.root().getPopups().isEmpty());
        }
    }

    @Test
    void dropdownPopupMenuTogglesOpensSubmenuAndRegistersAccelerators() {
        int[] hits = new int[2];
        Button hamburger = new Button("☰");
        PopupMenu menu = new PopupMenu();
        Menu file = menu.add(new Menu("File"));
        file.add(new MenuItem("New", () -> hits[0]++).accelerator("Ctrl+N"));
        menu.add(new MenuItem("Quit", () -> hits[1]++));
        hamburger.onAction(() -> menu.show(hamburger, dev.skui.core.Popup.Placement.BELOW));
        boolean[] closed = {false};
        menu.onClose(() -> closed[0] = true);
        try (Harness h = new Harness(Panel.row(4, hamburger))) {
            menu.registerAccelerators(h.root());
            h.click(hamburger);
            assertTrue(menu.isOpen());
            Component panel = h.root().getPopups().getFirst().content();
            assertTrue(panel.getY() >= hamburger.rootY() + hamburger.getHeight(), "opens below the button");

            h.click(hamburger); // a click on the invoker while open just closes it
            assertFalse(menu.isOpen());
            assertTrue(closed[0]);

            h.click(hamburger);
            h.key(dev.skui.platform.Keys.DOWN);
            h.key(dev.skui.platform.Keys.RIGHT); // open File submenu
            assertTrue(file.isOpen());
            h.key(dev.skui.platform.Keys.ENTER); // "New"
            assertEquals(1, hits[0]);
            assertFalse(menu.isOpen());

            h.ctrl('n'); // accelerator works while closed
            assertEquals(2, hits[0]);
        }
    }

    @Test
    void multiLineTooltipIsTallerThanSingleLine() {
        Label a = new Label("x");
        a.setTooltip("one\ntwo");
        try (Harness h = new Harness(Panel.row(4, a))) {
            h.root().pointerMoved(a.rootX() + 2, a.rootY() + 2, 0);
            h.platform.advance(800);
            h.render();
            Component tip = h.root().getPopups().getFirst().content();
            assertTrue(tip.getHeight() > 30);
        }
    }

    @Test
    void menuBarLivesInTitleBarAndCollapsesToHamburgerWhenNarrow() {
        int[] hits = {0};
        MenuBar bar = new MenuBar();
        Menu file = bar.add("File");
        file.add(new MenuItem("New", () -> hits[0]++).accelerator("Ctrl+N"));
        bar.add("Edit").add(new MenuItem("Undo", () -> {}));
        bar.add("View").add(new MenuItem("Zoom", () -> {}));
        Label body = new Label("content");
        try (Harness h = new Harness(Panel.row(4, body))) {
            h.frame.setMenuBar(bar);
            Button toggle = Button.flat(dev.skui.core.icon.Icons.MENU, "Toggle", () -> {});
            h.frame.getTitleBar().addLeading(toggle);
            h.render();
            assertInstanceOf(dev.skui.core.TitleBar.class, bar.getParent(), "menu bar sits in the title bar");
            assertTrue(bar.rootY() < 0, "above the content");
            assertEquals(0, h.frame.getContent().getY(), 0.01f, "content is not pushed down");
            assertTrue(toggle.rootX() >= bar.rootX() + bar.getWidth(), "app buttons follow the menu");
            assertFalse(bar.isCollapsed());

            FrameWindow fw = h.frame.frameWindow();
            Insets m = fw.nativeWindow().frameMargins();
            float s = fw.uiScale();
            java.util.function.BiFunction<Float, Float, dev.skui.platform.HitRegion> hit = (cx, cy) ->
                    fw.hitTest(m.left() + cx * s, m.top() + (cy + dev.skui.core.window.FrameWindow.TITLE_HEIGHT) * s);
            assertEquals(dev.skui.platform.HitRegion.CLIENT, hit.apply(file.rootX() + 10, file.rootY() + file.getHeight() / 2));
            assertEquals(dev.skui.platform.HitRegion.CAPTION, hit.apply(h.root().getWidth() / 2, -16f), "empty bar still drags");

            h.click(file);
            assertTrue(file.isOpen());
            assertTrue(h.root().getPopups().getFirst().content().getY() >= 0, "drops down below the title bar");
            h.key(Keys.ESCAPE);

            h.ctrl('n');
            assertEquals(1, hits[0], "accelerators work from the title bar");

            ((dev.skui.platform.headless.HeadlessWindow) fw.nativeWindow()).resize(Math.round(300 * s), Math.round(300 * s));
            h.render();
            assertTrue(bar.isCollapsed(), "narrow window: hamburger");
            assertEquals(0, file.getWidth(), 0.01f);
            h.key(Keys.F10);           // opens the hamburger with "File" armed
            h.key(Keys.RIGHT);         // into the File submenu
            h.key(Keys.ENTER);         // "New"
            assertEquals(2, hits[0]);

            ((dev.skui.platform.headless.HeadlessWindow) fw.nativeWindow()).resize(Math.round(900 * s), Math.round(400 * s));
            h.render();
            assertFalse(bar.isCollapsed());
        }
    }

    @Test
    void fixedSizeDialogNeverRequestsMinimumAboveItsSize() {
        try (Harness h = new Harness(Panel.row(4, new Label("x")))) {
            Dialog d = new Dialog(h.frame, "Tiny", true);
            d.setUiScale(1.1f);
            d.setContent(new Label("Hi"));
            d.setResizable(false);
            d.pack();
            d.show();
            HeadlessWindow nw = (dev.skui.platform.headless.HeadlessWindow) d.frameWindow().nativeWindow();
            assertEquals(0, nw.minimumWidth(), "fixed-size windows get no extra minimum");
            d.close();
        }
    }

    @Test
    void toastsStackBottomRightUpdateAndAutoDismiss() {
        try (Harness h = new Harness(Panel.row(4, new Label("x")))) {
            Toast a = Toast.show(h.frame, Toast.Kind.PROGRESS, "Running", "step 1");
            Toast b = Toast.show(h.frame, Toast.Kind.INFO, "Hello", "");
            h.render();
            Component ra = h.root().getPopups().get(0).content();
            Component rb = h.root().getPopups().get(1).content();
            assertTrue(rb.getY() > ra.getY(), "newest at the bottom");
            assertEquals(h.root().getWidth() - 16, rb.getX() + rb.getWidth(), 0.5f, "pinned to the right edge");
            assertEquals(h.root().getHeight() - 16, rb.getY() + rb.getHeight(), 0.5f, "pinned to the bottom");

            h.platform.advance(Toast.DEFAULT_DISMISS_MILLIS + 100);
            assertFalse(b.isShowing(), "info toast closes by itself");
            assertTrue(a.isShowing(), "progress toast stays");
            h.render();
            assertEquals(h.root().getHeight() - 16, ra.getY() + ra.getHeight(), 0.5f, "remaining toast moves down");

            a.progress(0.5).update(Toast.Kind.SUCCESS, "Done", "all good");
            h.platform.advance(Toast.DEFAULT_DISMISS_MILLIS + 100);
            assertFalse(a.isShowing());
            assertTrue(Toast.showing(h.root()).isEmpty());

            // clicking elsewhere does not dismiss toasts (they are not menus)
            Toast c = Toast.show(h.frame, Toast.Kind.ERROR, "Failed", "boom");
            boolean[] acted = {false};
            c.action("Retry", () -> acted[0] = true);
            h.render();
            h.root().pointerButton(5, 5, dev.skui.platform.PlatformEvent.MouseButton.LEFT, true, 0);
            h.root().pointerButton(5, 5, dev.skui.platform.PlatformEvent.MouseButton.LEFT, false, 0);
            assertTrue(c.isShowing());
        }
    }
}
