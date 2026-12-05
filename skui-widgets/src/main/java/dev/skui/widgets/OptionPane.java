package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Dialog;
import dev.skui.core.Skui;
import dev.skui.core.Window;
import dev.skui.core.geom.Insets;
import dev.skui.core.icon.Icon;
import dev.skui.core.icon.Icons;
import dev.skui.core.layout.BorderLayout;
import dev.skui.core.layout.FlexLayout;
import dev.skui.core.layout.FlexLayout.Flex;
import dev.skui.core.Spacer;
import dev.skui.core.theme.Theme;

import java.util.function.Consumer;

/**
 * Standard modal dialogs (Swing's JOptionPane). There is no nested event loop: results come back through a
 * callback once the user answers.
 */
public final class OptionPane {
    public enum Type { INFO, WARNING, ERROR, QUESTION }

    public enum Result { OK, YES, NO, CANCEL }

    private OptionPane() {}

    private static Icon icon(Type t) {
        return switch (t) { case INFO -> Icons.INFO; case WARNING -> Icons.WARNING; case ERROR -> Icons.ERROR; case QUESTION -> Icons.QUESTION; };
    }

    private static int iconColor(Component c, Type t) {
        Theme th = c.theme();
        return switch (t) { case INFO, QUESTION -> th.accent(); case WARNING -> th.warning(); case ERROR -> th.danger(); };
    }

    /** Builds a dialog with icon + message + extra content + a right-aligned button row. */
    static Dialog build(Window owner, String title, Type type, String message, Component extra, Button... buttons) {
        Dialog d = new Dialog(owner, title, true);
        d.setResizable(false);
        Panel content = new Panel(new BorderLayout(14, 14));
        content.setPadding(new Insets(10, 18, 16, 18));
        Icon ic = icon(type);
        Component glyph = new Component() {
            @Override protected dev.skui.core.geom.Size computePreferredSize() { return new dev.skui.core.geom.Size(32, 32); }
            @Override protected void paint(dev.skui.render.Graphics g) {
                int save = g.save();
                g.canvas().scale(2, 2);
                ic.paint(g, 0, 0, iconColor(this, type));
                g.restore(save);
            }
        };
        Panel top = new Panel(FlexLayout.column(4).align(FlexLayout.Align.START));
        top.add(glyph);
        content.add(top, BorderLayout.WEST);
        Panel center = Panel.column(10, new Label(message).wrap(true));
        if (extra != null) center.add(extra);
        content.add(center, BorderLayout.CENTER);
        Panel row = Panel.row(8);
        row.add(Spacer.glue());
        for (Button b : buttons) row.add(b);
        content.add(row, BorderLayout.SOUTH);
        d.setContent(content);
        d.pack();
        if (d.getWidth() < 360) d.setSize(360, d.getHeight());
        // re-pack height with wrapping at the final width
        return d;
    }

    public static void showMessage(Window owner, String title, String message, Type type) {
        showMessage(owner, title, message, type, null);
    }

    public static void showMessage(Window owner, String title, String message, Type type, Runnable onClose) {
        Button ok = Button.primary("OK", null);
        Dialog d = build(owner, title, type, message, null, ok);
        ok.onAction(d::close);
        if (onClose != null) d.addCloseListener(onClose);
        d.bindKey("Enter", ok::click);
        d.show();
        ok.requestFocus();
    }

    /** OK / Cancel confirmation. The callback receives {@link Result#OK} or {@link Result#CANCEL}. */
    public static void confirm(Window owner, String title, String message, Consumer<Result> result) {
        Result[] r = {Result.CANCEL};
        Button cancel = new Button("Cancel"), ok = Button.primary("OK", null);
        Dialog d = build(owner, title, Type.QUESTION, message, null, cancel, ok);
        ok.onAction(() -> { r[0] = Result.OK; d.close(); });
        cancel.onAction(d::close);
        d.addCloseListener(() -> result.accept(r[0]));
        d.bindKey("Enter", ok::click);
        d.show();
        ok.requestFocus();
    }

    /** Yes / No / Cancel question (e.g. "Save changes?"). */
    public static void ask(Window owner, String title, String message, Consumer<Result> result) {
        Result[] r = {Result.CANCEL};
        Button cancel = new Button("Cancel"), no = new Button("No"), yes = Button.primary("Yes", null);
        Dialog d = build(owner, title, Type.QUESTION, message, null, cancel, no, yes);
        yes.onAction(() -> { r[0] = Result.YES; d.close(); });
        no.onAction(() -> { r[0] = Result.NO; d.close(); });
        cancel.onAction(d::close);
        d.addCloseListener(() -> result.accept(r[0]));
        d.show();
        yes.requestFocus();
    }

    /** Asks for a line of text; the callback receives null when cancelled. */
    public static void input(Window owner, String title, String message, String initial, Consumer<String> result) {
        String[] r = {null};
        TextField field = new TextField(initial == null ? "" : initial, 24);
        field.setLayoutData(Flex.GROW);
        Button cancel = new Button("Cancel"), ok = Button.primary("OK", null);
        Dialog d = build(owner, title, Type.QUESTION, message, field, cancel, ok);
        ok.onAction(() -> { r[0] = field.getText(); d.close(); });
        field.onAction(ok::click);
        cancel.onAction(d::close);
        d.addCloseListener(() -> Skui.invokeLater(() -> result.accept(r[0])));
        d.show();
        field.requestFocus(true);
        field.selectAll();
    }
}
