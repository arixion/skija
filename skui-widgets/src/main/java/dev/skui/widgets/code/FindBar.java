package dev.skui.widgets.code;

import dev.skui.core.geom.Insets;
import dev.skui.core.icon.Icons;
import dev.skui.core.layout.BorderLayout;
import dev.skui.widgets.Button;
import dev.skui.widgets.CheckBox;
import dev.skui.widgets.Panel;
import dev.skui.widgets.TextField;

/**
 * Find and replace for a {@link CodeEditor}: Enter finds the next match, Shift+Enter the previous one, Escape
 * closes. Hidden until {@link #open()}.
 */
public class FindBar extends Panel {
    public final TextField find = new TextField("", 18);
    public final TextField replace = new TextField("", 14);
    public final CheckBox matchCase = new CheckBox("Aa");
    private final CodeEditor editor;

    public FindBar(CodeEditor editor) {
        super(new BorderLayout());
        this.editor = editor;
        find.setPlaceholder("Find");
        replace.setPlaceholder("Replace");
        find.onChange(s -> { search(); editor.find(true); });
        matchCase.onChange(b -> search());
        find.onAction(() -> editor.find(true));
        find.bindKey("Shift+Enter", () -> editor.find(false));
        replace.onAction(() -> editor.replace(replace.getText()));
        bindKey("Escape", this::close);
        matchCase.setTooltip("Match case");
        Panel findRow = new Panel(new BorderLayout()), replaceRow = new Panel(new BorderLayout());
        findRow.add(find, BorderLayout.CENTER);
        findRow.add(Panel.row(2, matchCase,
                Button.flat(Icons.CHEVRON_UP, "Previous (Shift+Enter)", () -> editor.find(false)),
                Button.flat(Icons.CHEVRON_DOWN, "Next (Enter)", () -> editor.find(true)),
                Button.flat(Icons.CLOSE, "Close (Escape)", this::close)), BorderLayout.EAST);
        replaceRow.add(replace, BorderLayout.CENTER);
        replaceRow.add(Panel.row(4,
                new Button("Replace", () -> editor.replace(replace.getText())),
                new Button("All", () -> editor.replaceAll(replace.getText()))), BorderLayout.EAST);
        Panel rows = Panel.column(4, findRow, replaceRow);
        add(rows, BorderLayout.CENTER);
        setPadding(new Insets(6, 8, 6, 8));
        setVisible(false);
    }

    private void search() { editor.search(find.getText(), matchCase.isSelected()); }

    /** Shows the bar with the selected text (if one line) to find, and focuses it. */
    public void open() {
        String sel = editor.getSelectedText();
        if (!sel.isEmpty() && !sel.contains("\n")) find.setText(sel);
        setVisible(true);
        getParent().revalidate();
        search();
        find.selectAll();
        find.requestFocus();
    }

    public void close() {
        if (!isVisible()) return;
        setVisible(false);
        getParent().revalidate();
        editor.search("", false);
        editor.requestFocus();
    }
}
