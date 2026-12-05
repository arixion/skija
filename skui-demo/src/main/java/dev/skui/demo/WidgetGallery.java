package dev.skui.demo;

import dev.skui.core.Component;
import dev.skui.core.Frame;
import dev.skui.core.Skui;
import dev.skui.core.Spacer;
import dev.skui.core.geom.Insets;
import dev.skui.core.icon.Icons;
import dev.skui.core.layout.BorderLayout;
import dev.skui.core.layout.FlexLayout;
import dev.skui.core.layout.FlexLayout.Flex;
import dev.skui.core.layout.GridBagLayout;
import dev.skui.core.layout.GridBagLayout.Constraints;
import dev.skui.core.layout.GridLayout;
import dev.skui.core.theme.Theme;
import dev.skui.widgets.*;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

/**
 * "SkuiSet": every Skui control in one window. Run with {@code ./gradlew :skui-demo:run}.
 * Options: {@code --exit-after-ms N}.
 */
public final class WidgetGallery {
    private final Frame frame = new Frame("Skui Widget Gallery");
    private final Label status = new Label("Ready").secondary();
    final TabbedPane tabs = new TabbedPane();

    public static void main(String[] args) {
        long exitAfter = -1;
        for (int i = 0; i < args.length; i++) if (args[i].equals("--exit-after-ms")) exitAfter = Long.parseLong(args[++i]);
        long ea = exitAfter;
        Skui.run(() -> {
            WidgetGallery g = new WidgetGallery();
            g.frame.show();
            new dev.skui.core.ProcessMonitor().attach(g.frame, 1000);
            if (ea > 0) Skui.schedule(ea, Skui::exit);
        });
    }

    WidgetGallery() {
        frame.setSize(940, 640);
        frame.setMenuBar(menuBar());
        tabs.addTab("Buttons", Icons.STAR, page(buttons()), false);
        tabs.addTab("Text", null, page(text()), false);
        tabs.addTab("Ranges", null, page(ranges()), false);
        tabs.addTab("Lists", null, page(lists()), false);
        tabs.addTab("Table", null, tablePage(), false);
        tabs.addTab("Tree", null, treePage(), false);
        tabs.addTab("Dialogs", null, page(dialogs()), false);
        tabs.addTab("Layouts", null, page(layouts()), false);
        tabs.onTabChange(i -> say("Switched to tab " + (i + 1)));

        Panel root = new Panel(new BorderLayout());
        root.add(toolBar(), BorderLayout.NORTH);
        Panel body = new Panel(new BorderLayout());
        body.setPadding(new Insets(4, 10, 0, 10));
        body.add(tabs, BorderLayout.CENTER);
        root.add(body, BorderLayout.CENTER);
        Panel statusBar = Panel.row(8, status, Spacer.glue(), new Label("Skui " + Runtime.version().feature()).secondary());
        statusBar.setPadding(new Insets(4, 12, 6, 12));
        root.add(statusBar, BorderLayout.SOUTH);
        frame.setContent(root);
        frame.setOnClosing(() -> true);
    }

    Frame frame() { return frame; }

    private void say(String s) { status.setText(s); }

    private static Component page(Component content) {
        Panel p = new Panel(new BorderLayout());
        p.setPadding(Insets.of(14));
        p.add(content);
        return new ScrollPane(p).bordered(false).trackWidth(true);
    }

    private static TitledPanel section(String title, Component... cs) {
        return new TitledPanel(title, cs);
    }

    // ---- menus & toolbar --------------------------------------------------------------------------

    private MenuBar menuBar() {
        MenuBar bar = new MenuBar();
        Menu file = bar.add("File");
        file.add(new MenuItem("New", Icons.NEW, () -> say("New")).accelerator("Ctrl+N"));
        file.add(new MenuItem("Open…", Icons.FOLDER, this::openFile).accelerator("Ctrl+O"));
        file.add(new MenuItem("Save As…", Icons.SAVE, this::saveFile).accelerator("Ctrl+Shift+S"));
        Menu recent = file.add(new Menu("Open Recent"));
        for (String r : List.of("notes.txt", "report.md", "budget.csv")) recent.add(r, () -> say("Open recent: " + r));
        file.addSeparator();
        file.add(new MenuItem("Quit", () -> frame.requestClose()).accelerator("Ctrl+Q"));

        Menu edit = bar.add("Edit");
        edit.add(new MenuItem("Undo", Icons.UNDO, () -> say("Undo")).accelerator("Ctrl+Z"));
        edit.add(new MenuItem("Redo", Icons.REDO, () -> say("Redo")).accelerator("Ctrl+Shift+Z"));
        edit.addSeparator();
        edit.add(new MenuItem("Cut", Icons.CUT, () -> say("Cut")));
        edit.add(new MenuItem("Copy", Icons.COPY, () -> say("Copy")));
        edit.add(new MenuItem("Paste", Icons.PASTE, () -> say("Paste")));
        MenuItem disabled = edit.add(new MenuItem("Disabled item"));
        disabled.setEnabled(false);

        Menu view = bar.add("View");
        view.add(new CheckMenuItem("Show Toolbar", true).onChange(b -> say("Toolbar " + (b ? "shown" : "hidden"))));
        view.add(new CheckMenuItem("Show Status Bar", true).onChange(b -> status.setVisible(b)));
        view.addSeparator();
        RadioMenuItem.Group themes = new RadioMenuItem.Group();
        Menu theme = view.add(new Menu("Theme"));
        theme.add(new RadioMenuItem("Follow System", themes, true, () -> frame.setTheme(null)));
        theme.add(new RadioMenuItem("Light", themes, false, () -> frame.setTheme(Theme.light())));
        theme.add(new RadioMenuItem("Dark", themes, false, () -> frame.setTheme(Theme.dark())));

        Menu help = bar.add("Help");
        help.add(new MenuItem("About Skui", Icons.INFO, () -> OptionPane.showMessage(frame, "About Skui",
                "Skui is a Swing-like UI toolkit drawn with Skia (Skija), with its own Wayland windowing written in pure Java FFM.",
                OptionPane.Type.INFO)).accelerator("F1"));
        return bar;
    }

    private ToolBar toolBar() {
        ToolBar tb = new ToolBar();
        tb.addButton(Icons.NEW, "New (Ctrl+N)", () -> say("New"));
        tb.addButton(Icons.FOLDER, "Open (Ctrl+O)", this::openFile);
        tb.addButton(Icons.SAVE, "Save", this::saveFile);
        tb.addSeparator();
        tb.addButton(Icons.UNDO, "Undo", () -> say("Undo"));
        tb.addButton(Icons.REDO, "Redo", () -> say("Redo"));
        tb.addSeparator();
        ToggleButton star = tb.addToggle(Icons.STAR, "Favourite");
        star.onChange(b -> say(b ? "Starred" : "Unstarred"));
        tb.addGlue();
        TextField search = TextField.withPlaceholder("Search…").leadingIcon(Icons.SEARCH).columns(18);
        search.onAction(() -> say("Search: " + search.getText()));
        tb.add(search);
        tb.addButton(Icons.SETTINGS, "Settings", () -> tabs.select(6));
        return tb;
    }

    private void openFile() {
        new FileChooser(FileChooser.Mode.OPEN, "Open File")
                .filters(FileChooser.ALL_FILES, new FileChooser.Filter("Text", "txt", "md", "java"), new FileChooser.Filter("Images", "png", "jpg", "webp"))
                .show(frame, p -> say(p == null ? "Open cancelled" : "Opened " + p));
    }

    private void saveFile() {
        new FileChooser(FileChooser.Mode.SAVE, "Save As").fileName("untitled.txt")
                .show(frame, p -> say(p == null ? "Save cancelled" : "Saved " + p));
    }

    // ---- pages ------------------------------------------------------------------------------------

    private Component buttons() {
        Button def = new Button("Default", () -> say("Default clicked"));
        Button primary = Button.primary("Primary", () -> say("Primary clicked"));
        Button flat = new Button("Flat", () -> say("Flat clicked")).kind(Button.Kind.FLAT);
        Button danger = new Button("Delete", Icons.TRASH).kind(Button.Kind.DANGER);
        danger.onAction(() -> say("Delete clicked"));
        Button withIcon = new Button("Refresh", Icons.REFRESH);
        withIcon.setTooltip("Buttons can have icons and tooltips");
        Button disabled = new Button("Disabled");
        disabled.setEnabled(false);
        Panel pushes = Panel.row(8, def, primary, flat, danger, withIcon, disabled);

        ButtonGroup align = new ButtonGroup();
        ToggleButton l = align.add(new ToggleButton("Left")), c = align.add(new ToggleButton("Center")), r = align.add(new ToggleButton("Right"));
        l.setSelected(true);
        ToggleButton bold = new ToggleButton("Bold");
        Panel toggles = Panel.row(4, l, c, r, Spacer.horizontal(16), bold);

        CheckBox all = new CheckBox("Select all");
        CheckBox a = new CheckBox("Apples", true), b = new CheckBox("Bananas"), ch = new CheckBox("Cherries", true);
        Runnable sync = () -> {
            int n = (a.isSelected() ? 1 : 0) + (b.isSelected() ? 1 : 0) + (ch.isSelected() ? 1 : 0);
            all.setSelected(n == 3);
            all.setIndeterminate(n > 0 && n < 3);
        };
        for (CheckBox x : List.of(a, b, ch)) x.onChange(v -> sync.run());
        all.onChange(v -> { if (!all.isIndeterminate()) for (CheckBox x : List.of(a, b, ch)) x.setSelected(v); sync.run(); });
        all.onAction(() -> { for (CheckBox x : List.of(a, b, ch)) x.setSelected(all.isSelected()); });
        sync.run();
        CheckBox disabledCheck = new CheckBox("Disabled", true);
        disabledCheck.setEnabled(false);
        Panel checks = Panel.column(2, all, indent(a), indent(b), indent(ch), disabledCheck);

        ButtonGroup size = new ButtonGroup();
        RadioButton s = new RadioButton("Small", size), m = new RadioButton("Medium", size), lg = new RadioButton("Large", size);
        m.setSelected(true);
        size.onSelectionChanged(x -> say("Size: " + x.getText()));
        Panel radios = Panel.column(2, s, m, lg);

        Switch wifi = new Switch("Wi-Fi", true), bt = new Switch("Bluetooth"), air = new Switch("Airplane mode");
        air.setEnabled(false);
        Panel switches = Panel.column(6, wifi, bt, air);

        Link link = new Link("Visit the Skija project", () -> say("Link clicked"));
        ColorButton color = new ColorButton(0xFF3584E4);
        color.onColorChange(cv -> say(String.format("Colour #%08X", cv)));

        Panel grid = new Panel(new GridLayout(1, 3, 12, 12));
        grid.add(section("Check boxes", checks));
        grid.add(section("Radio buttons", radios));
        grid.add(section("Switches", switches));
        return Panel.column(12,
                section("Push buttons", pushes),
                section("Toggle buttons", toggles),
                grid,
                section("Links & colour", Panel.row(16, link, new Label("Accent:"), color)));
    }

    private static Component indent(Component c) { Panel p = Panel.row(0, Spacer.horizontal(22), c); return p; }

    private Component text() {
        TextField name = TextField.withPlaceholder("Your name");
        name.setLayoutData(Flex.GROW);
        PasswordField pw = new PasswordField();
        pw.setPlaceholder("Password");
        CheckBox show = new CheckBox("Show");
        show.onChange(pw::setRevealed);
        TextField ro = new TextField("Read-only text you can select and copy");
        ro.setEditable(false);
        TextField dis = new TextField("Disabled");
        dis.setEnabled(false);
        Spinner age = new Spinner(0, 130, 30, 1);
        Spinner price = new Spinner(0, 1000, 9.99, 0.01);
        DatePicker date = new DatePicker(LocalDate.now());
        date.onDateChange(d -> say("Date: " + d));

        Panel form = new Panel(new GridBagLayout());
        String[] labels = {"Name", "Password", "Read-only", "Disabled", "Age", "Price", "Date"};
        Component[] fields = {name, Panel.row(8, pw, show), ro, dis, age, price, date};
        for (int i = 0; i < labels.length; i++) {
            form.add(new Label(labels[i] + ":"), new Constraints(0, i).anchor(GridBagLayout.Anchor.EAST));
            form.add(fields[i], new Constraints(1, i).weight(1, 0).fill(GridBagLayout.Fill.HORIZONTAL));
        }
        TextArea area = new TextArea("""
                A multi-line TextArea.

                Try: arrow keys, Ctrl+arrows (words), Shift to select, double-click a word,
                triple-click a line, Ctrl+C / Ctrl+V / Ctrl+Z, and right-click for the context menu.
                """, 8, 40);
        TextArea code = new TextArea("public static void main(String[] args) {\n    Skui.run(() -> new Frame(\"Hello\").show());\n}\n", 6, 40).monospace();
        Panel right = Panel.column(12, section("Text area", area.scrollable()), section("Monospace", code.scrollable()));
        Panel row = new Panel(new GridLayout(1, 2, 12, 12));
        row.add(section("Form (GridBagLayout)", form));
        row.add(right);
        return row;
    }

    private Component ranges() {
        ProgressBar progress = new ProgressBar(0.35);
        Label pct = new Label("35%");
        Slider slider = new Slider(0, 100, 35);
        slider.setLayoutData(Flex.GROW);
        slider.onChange(v -> { progress.setValue(v / 100); pct.setText(Math.round(v) + "%"); });
        Slider stepped = new Slider(0, 10, 4).step(1).ticks(11);
        stepped.setLayoutData(Flex.GROW);
        Label steppedValue = new Label("4");
        stepped.onChange(v -> steppedValue.setText(String.valueOf(v.intValue())));
        ProgressBar busy = new ProgressBar();
        busy.setIndeterminate(true);
        Slider vertical = new Slider(Orientation.VERTICAL, 0, 1, 0.6);
        Slider disabled = new Slider(0, 1, 0.3);
        disabled.setEnabled(false);
        Button run = new Button("Simulate task", Icons.REFRESH);
        ProgressBar task = new ProgressBar();
        run.onAction(() -> {
            run.setEnabled(false);
            double[] p = {0};
            dev.skui.platform.Cancellable[] t = new dev.skui.platform.Cancellable[1];
            t[0] = Skui.every(40, () -> {
                p[0] += 0.02;
                task.setValue(p[0]);
                if (p[0] >= 1) { t[0].cancel(); run.setEnabled(true); say("Task finished"); }
            });
        });
        return Panel.column(12,
                section("Slider drives progress", Panel.row(12, slider, pct), progress),
                section("Stepped slider with ticks", Panel.row(12, stepped, steppedValue)),
                section("Indeterminate progress", busy),
                section("Task", Panel.row(12, run, flexed(task))),
                section("Vertical & disabled", Panel.row(24, vertical, flexed(disabled))));
    }

    private static Component flexed(Component c) { c.setLayoutData(Flex.GROW); return c; }

    private Component lists() {
        List<String> fruits = List.of("Apple", "Apricot", "Banana", "Blueberry", "Cherry", "Date", "Elderberry", "Fig", "Grape",
                "Guava", "Kiwi", "Lemon", "Lime", "Mango", "Melon", "Nectarine", "Orange", "Papaya", "Peach", "Pear", "Plum",
                "Pomegranate", "Raspberry", "Strawberry", "Watermelon");
        ListView<String> single = new ListView<>(fruits).iconOf(f -> Icons.DOT);
        single.onSelectionChange(s -> say("Selected: " + s));
        single.onActivate(f -> OptionPane.showMessage(frame, "Fruit", "You picked " + f + ".", OptionPane.Type.INFO));
        ListView<String> multi = new ListView<>(fruits).selectionMode(ListView.SelectionMode.MULTIPLE);
        List<Integer> many = new ArrayList<>();
        for (int i = 1; i <= 100_000; i++) many.add(i);
        ListView<Integer> big = new ListView<>(many).textOf(i -> "Row " + i + " of 100,000");

        ComboBox<String> combo = new ComboBox<>(fruits);
        combo.onSelect(f -> say("Combo: " + f));
        ComboBox<String> sizes = new ComboBox<>("Small", "Medium", "Large", "Extra large");
        ComboBox<String> empty = new ComboBox<String>().placeholder("Choose…");
        empty.setItems(List.of("One", "Two", "Three"));
        empty.setSelectedIndex(-1);

        Panel lists = new Panel(new GridLayout(1, 3, 12, 12));
        lists.add(section("Single selection (Enter / double-click)", fixedHeight(single.scrollable(), 260)));
        lists.add(section("Multiple (Shift / Ctrl)", fixedHeight(multi.scrollable(), 260)));
        lists.add(section("Virtualized: 100,000 rows", fixedHeight(big.scrollable(), 260)));

        Expander more = new Expander("More options (expander)", Panel.column(6, new CheckBox("Remember choice"), new CheckBox("Notify me")), false);
        return Panel.column(12, lists, section("Combo boxes", Panel.row(12, combo, sizes, empty)), more);
    }

    private static Component fixedHeight(Component c, float h) { c.setPreferredSize(200, h); return c; }

    private record Person(String name, String city, int age, double salary, boolean active) {}

    private Component tablePage() {
        String[] first = {"Ada", "Alan", "Grace", "Linus", "Margaret", "Dennis", "Barbara", "Ken", "Edsger", "Donald", "Frances", "John"};
        String[] last = {"Lovelace", "Turing", "Hopper", "Torvalds", "Hamilton", "Ritchie", "Liskov", "Thompson", "Dijkstra", "Knuth", "Allen", "McCarthy"};
        String[] cities = {"London", "Berlin", "Tokyo", "Kolkata", "New York", "Helsinki", "Paris", "Toronto", "Sydney"};
        Random rnd = new Random(42);
        List<Person[]> rows = new ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            rows.add(new Person[]{new Person(first[rnd.nextInt(first.length)] + " " + last[rnd.nextInt(last.length)],
                    cities[rnd.nextInt(cities.length)], 20 + rnd.nextInt(50), 30000 + rnd.nextInt(120000), rnd.nextBoolean())});
        }
        Table<Person[]> table = new Table<>();
        table.addColumn("Name", p -> p[0].name()).width(200).editable((p, v) -> p[0] = new Person(v, p[0].city(), p[0].age(), p[0].salary(), p[0].active()));
        table.addColumn("City", p -> p[0].city()).width(140);
        table.addColumn("Age", p -> p[0].age()).width(70).align(Table.Align.RIGHT)
                .editable((p, v) -> { try { p[0] = new Person(p[0].name(), p[0].city(), Integer.parseInt(v.trim()), p[0].salary(), p[0].active()); } catch (NumberFormatException ignored) {} });
        table.addColumn("Salary", p -> p[0].salary()).width(120).align(Table.Align.RIGHT).format(v -> String.format("$%,.0f", (Double) v));
        table.addColumn("Active", p -> p[0].active()).width(70).align(Table.Align.CENTER)
                .editable((p, v) -> p[0] = new Person(p[0].name(), p[0].city(), p[0].age(), p[0].salary(), Boolean.parseBoolean(v)));
        table.setRows(rows);
        table.onSelectionChange(s -> say(s.size() + " row(s) selected"));
        PopupMenu ctx = new PopupMenu();
        ctx.add(new MenuItem("Copy name", Icons.COPY, () -> { Person[] r = table.getSelectedRow(); if (r != null) Skui.clipboard().setText(r[0].name()); }));
        ctx.add(new MenuItem("Delete row", Icons.TRASH, () -> say("Delete (demo)")));
        ctx.attachTo(table);
        Label hint = new Label("5,000 rows. Click headers to sort, drag header edges to resize, double-click Name/Age or press F2 to edit, click Active to toggle, right-click for a menu.").secondary().wrap(true);
        Panel p = new Panel(new BorderLayout(8, 8));
        p.setPadding(Insets.of(14));
        p.add(hint, BorderLayout.NORTH);
        p.add(table, BorderLayout.CENTER);
        return p;
    }

    private Component treePage() {
        TreeNode<String> root = new TreeNode<>("Skui");
        TreeNode<String> platform = root.add("Platform");
        for (String s : List.of("platform-api", "platform-linux", "platform-wayland", "platform-headless")) platform.add(s).leaf(true);
        TreeNode<String> core = root.add("Core");
        for (String s : List.of("Component", "Container", "RootPane", "Layouts", "Theme")) core.add(s).leaf(true);
        TreeNode<String> widgets = root.add("Widgets");
        for (String s : List.of("Buttons", "Text", "Lists", "Tables", "Trees", "Menus", "Dialogs")) widgets.add(s).leaf(true);
        Tree<String> tree = new Tree<>(root).iconOf(n -> n.isLeaf() ? Icons.FILE : Icons.FOLDER);
        tree.expand(core);
        tree.onSelectionChange(n -> say("Tree: " + n.value()));

        Path home = Path.of(System.getProperty("user.home"));
        TreeNode<Path> fsRoot = TreeNode.lazy(home, dir -> {
            if (!java.nio.file.Files.isDirectory(dir)) return List.of();
            try (Stream<Path> s = java.nio.file.Files.list(dir)) {
                return s.filter(p -> !p.getFileName().toString().startsWith(".")).sorted().limit(500).toList();
            } catch (Exception e) { return List.of(); }
        }, p -> !java.nio.file.Files.isDirectory(p));
        Tree<Path> fs = new Tree<>(fsRoot).textOf(p -> p.getFileName() == null ? p.toString() : p.getFileName().toString())
                .iconOf(n -> java.nio.file.Files.isDirectory(n.value()) ? Icons.FOLDER : Icons.FILE);
        fs.onSelectionChange(n -> say(n.value().toString()));

        SplitPane split = new SplitPane(Orientation.HORIZONTAL, section("Static tree", tree.scrollable()), section("Lazy file system tree (home folder)", fs.scrollable())).ratio(0.4f);
        Panel p = new Panel(new BorderLayout());
        p.setPadding(Insets.of(14));
        p.add(split);
        return p;
    }

    private Component dialogs() {
        Button info = new Button("Information", () -> OptionPane.showMessage(frame, "Information", "This is an informational message.", OptionPane.Type.INFO));
        Button warn = new Button("Warning", () -> OptionPane.showMessage(frame, "Warning", "Disk space is running low.", OptionPane.Type.WARNING));
        Button err = new Button("Error", () -> OptionPane.showMessage(frame, "Error", "Something went wrong while saving the file.", OptionPane.Type.ERROR));
        Button confirm = new Button("Confirm", () -> OptionPane.confirm(frame, "Confirm", "Do you really want to continue?", r -> say("Confirm: " + r)));
        Button ask = new Button("Yes / No / Cancel", () -> OptionPane.ask(frame, "Unsaved changes", "Save changes to \"report.md\" before closing?", r -> say("Answer: " + r)));
        Button input = new Button("Input", () -> OptionPane.input(frame, "Rename", "New name:", "untitled", r -> say(r == null ? "Input cancelled" : "Input: " + r)));
        Button open = new Button("Open file…", Icons.FOLDER);
        open.onAction(this::openFile);
        Button save = new Button("Save file…", Icons.SAVE);
        save.onAction(this::saveFile);
        Button dir = new Button("Choose folder…", () -> new FileChooser(FileChooser.Mode.DIRECTORY, "Choose Folder").show(frame, p -> say("Folder: " + p)));
        Button color = new Button("Colour…", () -> ColorChooser.showDialog(frame, "Pick a Colour", 0xFF3584E4, c -> say(c == null ? "Colour cancelled" : String.format("Colour #%08X", c))));

        Calendar cal = new Calendar();
        cal.onChange(d -> say("Calendar: " + d));
        ColorChooser inline = new ColorChooser(0xFF33D17A);

        Panel pickers = Panel.row(16, section("Calendar", cal), section("Colour chooser", inline));
        pickers.setLayout(FlexLayout.row(12).align(FlexLayout.Align.START));
        return Panel.column(12,
                section("Message dialogs", Panel.row(8, info, warn, err)),
                section("Questions", Panel.row(8, confirm, ask, input)),
                section("Choosers", Panel.row(8, open, save, dir, color)),
                pickers);
    }

    private Component layouts() {
        Panel border = new Panel(new BorderLayout(4, 4));
        border.add(box("North"), BorderLayout.NORTH);
        border.add(box("South"), BorderLayout.SOUTH);
        border.add(box("West"), BorderLayout.WEST);
        border.add(box("East"), BorderLayout.EAST);
        border.add(box("Center"), BorderLayout.CENTER);
        border.setPreferredSize(300, 160);

        Panel flow = new Panel(new dev.skui.core.layout.FlowLayout());
        for (String s : "FlowLayout wraps its children onto new rows when space runs out".split(" ")) flow.add(new Button(s));

        Panel grid = new Panel(new GridLayout(3, 3, 4, 4));
        for (int i = 1; i <= 9; i++) grid.add(box(String.valueOf(i)));
        grid.setPreferredSize(200, 120);

        Panel flex = Panel.row(8, box("fixed"), flexed(box("grow 1")), growBy(box("grow 2"), 2), box("fixed"));

        Panel rowOne = new Panel(new GridLayout(1, 2, 12, 12));
        rowOne.add(section("BorderLayout", border));
        rowOne.add(section("GridLayout", grid));
        return Panel.column(12, rowOne, section("FlowLayout", flow), section("FlexLayout (row with grow factors)", flex));
    }

    private static Component growBy(Component c, float g) { c.setLayoutData(new Flex(g)); return c; }

    private static Component box(String text) {
        Label l = new Label(text).align(Label.Align.CENTER);
        l.setPadding(Insets.of(6));
        Panel p = new Panel(new BorderLayout()).card();
        p.setPadding(Insets.of(2));
        p.add(l);
        return p;
    }
}
