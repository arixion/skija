package dev.skui.widgets;

import dev.skui.core.Dialog;
import dev.skui.core.Window;
import dev.skui.core.geom.Insets;
import dev.skui.core.icon.Icons;
import dev.skui.core.layout.BorderLayout;
import dev.skui.core.layout.FlexLayout.Flex;
import dev.skui.core.Spacer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.DecimalFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * A Skui-drawn file dialog: places sidebar, path bar, sortable file table, filename field and an extension
 * filter. Modes: open a file, save a file, or choose a directory. The result (or null) arrives via callback.
 */
public final class FileChooser {
    public enum Mode { OPEN, SAVE, DIRECTORY }

    /** A named list of extensions, e.g. {@code new Filter("Images", "png", "jpg")}; no extensions = all files. */
    public record Filter(String name, String... extensions) {
        boolean accepts(Path p) {
            if (extensions.length == 0 || Files.isDirectory(p)) return true;
            String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
            for (String e : extensions) if (n.endsWith("." + e.toLowerCase(Locale.ROOT))) return true;
            return false;
        }

        @Override public String toString() { return extensions.length == 0 ? name : name + " (" + String.join(", ", extensions) + ")"; }
    }

    public static final Filter ALL_FILES = new Filter("All files");

    private record Entry(Path path, boolean dir, long size, long modified) {
        String name() { return path.getFileName() == null ? path.toString() : path.getFileName().toString(); }
    }

    private final Mode mode;
    private final String title;
    private final List<Filter> filters = new ArrayList<>(List.of(ALL_FILES));
    private Path dir = Path.of(System.getProperty("user.home"));
    private String initialName = "";
    private boolean showHidden;

    public FileChooser(Mode mode, String title) { this.mode = mode; this.title = title; }

    public FileChooser directory(Path d) { if (d != null && Files.isDirectory(d)) dir = d; return this; }

    public FileChooser fileName(String n) { initialName = n; return this; }

    public FileChooser filters(Filter... fs) { filters.clear(); filters.addAll(List.of(fs)); return this; }

    public void show(Window owner, Consumer<Path> result) {
        Path[] chosen = {null};
        Dialog d = new Dialog(owner, title, true);
        d.setSize(760, 480);

        Table<Entry> table = new Table<>();
        table.multiSelect(false);
        DateTimeFormatter df = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());
        Table.Column<Entry> nameCol = table.addColumn("Name", e -> (e.dir ? "\u0000" : "\u0001") + e.name()).width(330)
                .format(v -> String.valueOf(v).substring(1));
        table.addColumn("Size", e -> e.dir ? -1L : e.size).width(90).align(Table.Align.RIGHT).format(v -> (Long) v < 0 ? "—" : humanSize((Long) v));
        table.addColumn("Modified", e -> e.modified).width(150).format(v -> df.format(java.time.Instant.ofEpochMilli((Long) v)));
        table.sortBy(nameCol, true);

        TextField pathField = new TextField(dir.toString());
        pathField.setLayoutData(Flex.GROW);
        TextField nameField = new TextField(initialName, 30);
        nameField.setLayoutData(Flex.GROW);
        ComboBox<Filter> filterBox = new ComboBox<>(filters);
        CheckBox hidden = new CheckBox("Hidden files");

        Path[] current = {dir};
        Runnable[] load = new Runnable[1];
        Consumer<Path> navigate = p -> {
            if (p == null || !Files.isDirectory(p)) return;
            current[0] = p.toAbsolutePath().normalize();
            pathField.setText(current[0].toString());
            load[0].run();
        };
        load[0] = () -> {
            List<Entry> es = new ArrayList<>();
            Filter f = filterBox.getSelectedItem();
            try (Stream<Path> s = Files.list(current[0])) {
                s.forEach(p -> {
                    try {
                        if (!showHidden && Files.isHidden(p)) return;
                        BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
                        if (mode == Mode.DIRECTORY && !a.isDirectory()) return;
                        if (f != null && !f.accepts(p)) return;
                        es.add(new Entry(p, a.isDirectory(), a.size(), a.lastModifiedTime().toMillis()));
                    } catch (IOException ignored) {}
                });
            } catch (IOException e) {
                OptionPane.showMessage(d, "Cannot open folder", e.getMessage(), OptionPane.Type.ERROR);
            }
            table.setRows(es);
        };
        hidden.onChange(b -> { showHidden = b; load[0].run(); });
        filterBox.onSelect(f -> load[0].run());
        pathField.onAction(() -> navigate.accept(Path.of(pathField.getText().replaceFirst("^~", System.getProperty("user.home")))));

        Button ok = Button.primary(mode == Mode.SAVE ? "Save" : mode == Mode.DIRECTORY ? "Choose" : "Open", null);
        Button cancel = new Button("Cancel", d::close);
        Runnable accept = () -> {
            Entry sel = table.getSelectedRow();
            String name = nameField.getText().trim();
            if (mode == Mode.DIRECTORY) { chosen[0] = sel != null && sel.dir ? sel.path : current[0]; d.close(); return; }
            if (!name.isEmpty()) {
                Path p = current[0].resolve(name);
                if (Files.isDirectory(p)) { navigate.accept(p); nameField.setText(""); return; }
                if (mode == Mode.OPEN && !Files.exists(p)) { OptionPane.showMessage(d, "File not found", p + " does not exist.", OptionPane.Type.WARNING); return; }
                if (mode == Mode.SAVE && Files.exists(p)) {
                    OptionPane.confirm(d, "Replace file?", "\"" + name + "\" already exists. Replace it?", r -> {
                        if (r == OptionPane.Result.OK) { chosen[0] = p; d.close(); }
                    });
                    return;
                }
                chosen[0] = p;
                d.close();
            } else if (sel != null && sel.dir) navigate.accept(sel.path);
        };
        ok.onAction(accept);
        nameField.onAction(accept);
        table.onSelectionChange(rows -> { if (!rows.isEmpty() && !rows.getFirst().dir) nameField.setText(rows.getFirst().name()); });
        table.onActivate(e -> { if (e.dir) navigate.accept(e.path); else { nameField.setText(e.name()); accept.run(); } });

        // places sidebar
        List<Path> places = new ArrayList<>();
        Path home = Path.of(System.getProperty("user.home"));
        places.add(home);
        for (String s : new String[]{"Desktop", "Documents", "Downloads", "Pictures", "Music", "Videos"}) if (Files.isDirectory(home.resolve(s))) places.add(home.resolve(s));
        places.add(Path.of("/"));
        ListView<Path> sidebar = new ListView<>(places)
                .textOf(p -> p.equals(home) ? "Home" : p.getFileName() == null ? "Computer" : p.getFileName().toString())
                .iconOf(p -> p.equals(home) ? Icons.HOME : Icons.FOLDER);
        sidebar.onSelectionChange(s -> { if (!s.isEmpty()) navigate.accept(s.getFirst()); });

        Button up = Button.flat(Icons.ARROW_UP, "Parent folder", () -> navigate.accept(current[0].getParent()));
        Button homeBtn = Button.flat(Icons.HOME, "Home", () -> navigate.accept(home));
        Button newFolder = Button.flat(Icons.PLUS, "New folder", () -> OptionPane.input(d, "New Folder", "Folder name:", "New Folder", n -> {
            if (n == null || n.isBlank()) return;
            try { Files.createDirectory(current[0].resolve(n.trim())); load[0].run(); }
            catch (IOException e) { OptionPane.showMessage(d, "Cannot create folder", e.toString(), OptionPane.Type.ERROR); }
        }));
        Panel topBar = Panel.row(4, up, homeBtn, pathField, newFolder);

        Panel bottom = new Panel(new BorderLayout(8, 8));
        Panel nameRow = Panel.row(8, new Label(mode == Mode.DIRECTORY ? "Folder:" : "Name:"), nameField, filterBox);
        if (mode == Mode.DIRECTORY) nameField.setEnabled(false);
        bottom.add(nameRow, BorderLayout.NORTH);
        Panel buttons = Panel.row(8, hidden, Spacer.glue(), cancel, ok);
        bottom.add(buttons, BorderLayout.SOUTH);

        ScrollPane side = sidebar.scrollable().bordered(false);
        side.setPreferredSize(150, 200);
        SplitPane split = new SplitPane(Orientation.HORIZONTAL, side, table).ratio(0.22f).minimums(100, 300);

        Panel root = new Panel(new BorderLayout(8, 8));
        root.setPadding(new Insets(6, 12, 12, 12));
        root.add(topBar, BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        d.setContent(root);
        d.addCloseListener(() -> result.accept(chosen[0]));
        navigate.accept(dir);
        d.show();
        if (mode == Mode.SAVE) nameField.requestFocus(true); else table.requestFocus(true);
    }

    private static String humanSize(long b) {
        if (b < 1024) return b + " B";
        String[] u = {"KB", "MB", "GB", "TB"};
        double v = b;
        int i = -1;
        while (v >= 1024 && i < u.length - 1) { v /= 1024; i++; }
        return new DecimalFormat("0.#").format(v) + " " + u[i];
    }
}
