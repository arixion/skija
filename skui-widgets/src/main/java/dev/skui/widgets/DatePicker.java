package dev.skui.widgets;

import dev.skui.core.Popup;
import dev.skui.core.RootPane;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icons;
import dev.skui.core.layout.BorderLayout;
import dev.skui.core.theme.Metrics;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A date field with a calendar drop-down. Typing a date in the locale's format also works. */
public class DatePicker extends TextField {
    private static final float BTN = 26;
    private final DateTimeFormatter fmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);
    private LocalDate date;
    private Popup popup;
    private final List<Consumer<LocalDate>> listeners = new ArrayList<>();

    public DatePicker() { this(LocalDate.now()); }

    public DatePicker(LocalDate d) {
        columns(11);
        setDate(d);
        onAction(this::commit);
        addFocusListener(f -> { if (!f) commit(); });
    }

    public LocalDate getDate() { return date; }

    public void setDate(LocalDate d) {
        boolean changed = d != null && !d.equals(date);
        date = d;
        setText(d == null ? "" : fmt.format(d));
        if (changed) for (Consumer<LocalDate> l : List.copyOf(listeners)) l.accept(d);
    }

    public void onDateChange(Consumer<LocalDate> l) { listeners.add(l); }

    private void commit() {
        try { setDate(LocalDate.parse(getText().trim(), fmt)); }
        catch (DateTimeParseException e) { setDate(date); }
    }

    public void showCalendar() {
        RootPane root = getRootPane();
        if (root == null || (popup != null && popup.isOpen())) return;
        commit();
        Calendar cal = new Calendar(date != null ? date : LocalDate.now());
        Panel box = new Panel(new BorderLayout()) {
            @Override protected void paint(Graphics g) {
                g.color(theme().popupBackground()).fillRoundRect(0, 0, getWidth(), getHeight(), Metrics.RADIUS);
            }
        };
        box.setPadding(Insets.of(6));
        box.add(cal);
        cal.onPick(d -> { setDate(d); popup.close(); requestFocus(); });
        popup = root.showPopup(box, this, boundsInRoot(), Popup.Placement.BELOW, 0);
        popup.keyTarget(cal).onClose(() -> { popup = null; repaint(); });
    }

    @Override
    protected float textRight() { return getWidth() - BTN - 4; }

    @Override
    protected Size computePreferredSize() {
        Size s = super.computePreferredSize();
        return new Size(s.width() + BTN, s.height());
    }

    @Override
    protected void onKey(KeyEvent e) {
        if ((e.is(Keys.DOWN) && e.isAlt()) || e.is(Keys.F4)) { showCalendar(); e.consume(); return; }
        if (e.is(Keys.UP) && date != null) { setDate(date.plusDays(1)); e.consume(); return; }
        if (e.is(Keys.DOWN) && date != null) { setDate(date.minusDays(1)); e.consume(); return; }
        super.onKey(e);
    }

    @Override
    protected void onMouse(MouseEvent e) {
        if (e.x() >= getWidth() - BTN - 2 && e.type() == MouseEvent.Type.PRESSED && e.isLeft()) {
            if (popup != null && popup.isOpen()) popup.close(); else showCalendar();
            return;
        }
        super.onMouse(e);
    }

    @Override
    protected void paint(Graphics g) {
        super.paint(g);
        Icons.CALENDAR.paint(g, getWidth() - BTN + 2, (getHeight() - 16) / 2, isEnabledInHierarchy() ? theme().secondaryText() : theme().disabledText());
    }
}
