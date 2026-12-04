package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Popup;
import dev.skui.core.RootPane;
import dev.skui.core.Skui;
import dev.skui.core.Window;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Rect;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.icon.Icons;
import dev.skui.core.layout.FlexLayout;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Cancellable;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PaintStrokeCap;

import java.util.ArrayList;
import java.util.List;

/**
 * An in-window notification ("toast") stacked at the bottom-right of the window, newest at the bottom.
 * A toast can be updated while it shows, so one toast can follow a background job from "in progress" (with a
 * progress bar) to "done". Toasts close by themselves after a few seconds, except while in progress or while
 * the pointer rests on them, and never steal focus.
 *
 * <pre>{@code
 * Toast t = Toast.show(window, Toast.Kind.PROGRESS, "Running tests", "Compiling…");
 * t.progress(0.4).message("Running 12 tests…");
 * t.update(Toast.Kind.SUCCESS, "Tests passed", "12 tests in 3.1 s").action("View", this::openReport);
 * }</pre>
 */
public final class Toast {
    public enum Kind { INFO, SUCCESS, WARNING, ERROR, PROGRESS }

    public static final long DEFAULT_DISMISS_MILLIS = 6000;
    private static final float WIDTH = 340, MARGIN = 16, GAP = 8;
    private static final int MAX_SHOWN = 5;
    private static final String HOST_KEY = "skui.toasts";

    private final RootPane root;
    private final View view = new View();
    private Popup popup;
    private Kind kind;
    private String title, message;
    private long dismissMillis;
    private boolean dismissExplicit;
    private Cancellable timer;
    private Runnable onDismiss;

    private Toast(RootPane root, Kind kind, String title, String message) {
        this.root = root;
        set(kind, title, message);
    }

    /** Shows a toast in {@code window}. */
    public static Toast show(Window window, Kind kind, String title, String message) {
        return show(window.getRootPane(), kind, title, message);
    }

    /** Shows a toast in the window containing {@code c}. */
    public static Toast show(Component c, Kind kind, String title, String message) {
        RootPane r = c instanceof RootPane rp ? rp : c.getRootPane();
        if (r == null) throw new IllegalStateException("component is not in a window");
        return show(r, kind, title, message);
    }

    private static Toast show(RootPane root, Kind kind, String title, String message) {
        Toast t = new Toast(root, kind, title, message);
        t.open();
        return t;
    }

    /** Toasts showing in this window, oldest first. */
    public static List<Toast> showing(RootPane root) { return List.copyOf(stack(root)); }

    @SuppressWarnings("unchecked")
    private static List<Toast> stack(RootPane root) {
        Object o = root.getClientProperty(HOST_KEY);
        if (o instanceof List<?> l) return (List<Toast>) l;
        List<Toast> l = new ArrayList<>();
        root.putClientProperty(HOST_KEY, l);
        return l;
    }

    // ---- state ------------------------------------------------------------------------------------

    public Kind kind() { return kind; }
    public String title() { return title; }
    public String message() { return message; }
    public boolean isShowing() { return popup != null && popup.isOpen(); }

    /** Changes kind, title and message; switching from PROGRESS to a final kind starts the dismiss timer. */
    public Toast update(Kind kind, String title, String message) {
        set(kind, title, message);
        restartTimer();
        return this;
    }

    public Toast message(String message) {
        this.message = message == null ? "" : message;
        view.refresh();
        return this;
    }

    /** Progress 0..1 for PROGRESS toasts; a negative value shows an indeterminate bar. */
    public Toast progress(double fraction) {
        view.bar.setIndeterminate(fraction < 0);
        if (fraction >= 0) view.bar.setValue(fraction);
        return this;
    }

    /** A button in the toast (e.g. "View", "Undo"); pressing it runs {@code action} and dismisses the toast. */
    public Toast action(String label, Runnable action) {
        view.setAction(label, () -> { dismiss(); action.run(); });
        return this;
    }

    /** Closes after {@code millis} (0 = only when dismissed). Default: 6 s, never while in progress. */
    public Toast dismissAfter(long millis) {
        dismissMillis = millis;
        dismissExplicit = true;
        restartTimer();
        return this;
    }

    public Toast onDismiss(Runnable r) { onDismiss = r; return this; }

    public void dismiss() {
        if (timer != null) { timer.cancel(); timer = null; }
        if (popup != null) popup.close();
    }

    private void set(Kind kind, String title, String message) {
        this.kind = kind;
        this.title = title == null ? "" : title;
        this.message = message == null ? "" : message;
        if (!dismissExplicit) dismissMillis = kind == Kind.PROGRESS ? 0 : DEFAULT_DISMISS_MILLIS;
        view.refresh();
    }

    // ---- showing ----------------------------------------------------------------------------------

    private void open() {
        List<Toast> stack = stack(root);
        while (stack.size() >= MAX_SHOWN) stack.getFirst().dismiss();
        popup = root.showPopup(view, null, new Rect(0, 0, 1, 1), Popup.Placement.AT_POINT, 0)
                .autoClose(false).positioner(this::place);
        popup.onClose(() -> {
            stack(root).remove(this);
            if (timer != null) { timer.cancel(); timer = null; }
            view.stopSpinner();
            if (onDismiss != null) onDismiss.run();
        });
        stack.add(this);
        restartTimer();
    }

    /** Bottom-right corner; each toast sits above the ones shown after it. */
    private Rect place(Size rootSize, Size pref) {
        List<Toast> stack = stack(root);
        float w = Math.min(WIDTH, rootSize.width() - 2 * MARGIN);
        float bottom = rootSize.height() - MARGIN;
        for (int i = stack.size() - 1; i >= 0; i--) {
            Toast t = stack.get(i);
            float h = t.view.heightForWidth(w);
            if (t == this) return new Rect(rootSize.width() - MARGIN - w, bottom - h, w, h);
            bottom -= h + GAP;
        }
        return new Rect(rootSize.width() - MARGIN - w, bottom, w, view.heightForWidth(w));
    }

    private void restartTimer() {
        if (timer != null) { timer.cancel(); timer = null; }
        if (!isShowing() || dismissMillis <= 0) return;
        timer = Skui.schedule(dismissMillis, this::timerFired);
    }

    private void timerFired() {
        timer = null;
        if (!isShowing()) return;
        Rect b = view.getBounds();
        if (b.contains(root.getPointerX(), root.getPointerY())) { // reading it: wait
            timer = Skui.schedule(1500, this::timerFired);
            return;
        }
        dismiss();
    }

    // ---- view -------------------------------------------------------------------------------------

    private final class View extends Panel {
        final KindIcon icon = new KindIcon();
        final Label titleLabel = new Label("").wrap(true).font(Style.bold());
        final Label messageLabel = new Label("").wrap(true).secondary();
        final ProgressBar bar = new ProgressBar() {
            @Override protected Size computePreferredSize() { return new Size(100, 4); }
        };
        final Panel actions = Panel.row(4);
        final Panel body = new Panel(FlexLayout.column(4).align(FlexLayout.Align.STRETCH));

        View() {
            super(FlexLayout.row(10).align(FlexLayout.Align.START));
            setPadding(new Insets(12, 12, 12, 14));
            body.add(titleLabel);
            body.add(messageLabel);
            body.add(bar);
            body.add(actions);
            body.setLayoutData(FlexLayout.Flex.GROW);
            actions.setVisible(false);
            Button close = Button.flat(Icons.CLOSE, "Dismiss", Toast.this::dismiss);
            add(icon);
            add(body);
            add(close);
        }

        void refresh() {
            titleLabel.setText(title);
            messageLabel.setText(message);
            messageLabel.setVisible(!message.isEmpty());
            bar.setVisible(kind == Kind.PROGRESS);
            if (kind == Kind.PROGRESS) icon.startSpinner(); else icon.stopSpinner();
            icon.repaint();
            revalidate();
            repaint();
        }

        void setAction(String label, Runnable r) {
            actions.removeAll();
            Button b = new Button(label).kind(Button.Kind.DEFAULT);
            b.onAction(r);
            actions.add(b);
            actions.setVisible(true);
            revalidate();
        }

        void stopSpinner() { icon.stopSpinner(); }

        @Override
        protected void paint(Graphics g) {
            g.color(theme().popupBackground()).fillRoundRect(0, 0, getWidth(), getHeight(), Metrics.RADIUS);
        }
    }

    /** The coloured status glyph; a spinning arc while in progress. */
    private final class KindIcon extends Component {
        private float angle;
        private Cancellable spin;

        @Override protected Size computePreferredSize() { return new Size(20, 20); }

        void startSpinner() {
            if (spin == null) spin = Skui.every(16, () -> { angle = (angle + 7) % 360; repaint(); });
        }

        void stopSpinner() {
            if (spin != null) { spin.cancel(); spin = null; }
        }

        @Override
        protected void paint(Graphics g) {
            Theme t = theme();
            if (kind == Kind.PROGRESS) {
                try (Paint p = new Paint().setAntiAlias(true).setMode(PaintMode.STROKE).setStrokeWidth(2.2f).setStrokeCap(PaintStrokeCap.ROUND)) {
                    g.canvas().drawCircle(10, 10, 7.5f, p.setColor(t.trackBackground()));
                    g.canvas().drawArc(2.5f, 2.5f, 17.5f, 17.5f, angle, 100, false, p.setColor(t.accent()));
                }
                return;
            }
            Icon i = switch (kind) {
                case SUCCESS -> Icons.CHECK;
                case WARNING -> Icons.WARNING;
                case ERROR -> Icons.ERROR;
                default -> Icons.INFO;
            };
            int c = switch (kind) {
                case SUCCESS -> t.success();
                case WARNING -> t.warning();
                case ERROR -> t.danger();
                default -> t.accent();
            };
            int save = g.save();
            g.translate(-1, -1);
            g.canvas().scale(1.375f, 1.375f);
            i.paint(g, 0, 0, c);
            g.restore(save);
        }
    }
}
