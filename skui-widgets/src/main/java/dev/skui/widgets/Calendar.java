package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icons;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Month view date picker with keyboard navigation (arrows, PageUp/PageDown for months, Home = today). */
public class Calendar extends Component {
    private static final float CELL = 30, HEAD = 34, DOW = 22;
    private LocalDate selected;
    private YearMonth shown;
    private final DayOfWeek firstDay = WeekFields.of(Locale.getDefault()).getFirstDayOfWeek();
    private int hoverCell = -1, hoverNav;
    private final List<Consumer<LocalDate>> listeners = new ArrayList<>();
    private final List<Consumer<LocalDate>> pickListeners = new ArrayList<>();

    public Calendar() { this(LocalDate.now()); }

    public Calendar(LocalDate date) {
        selected = date;
        shown = YearMonth.from(date);
        setFocusable(true);
    }

    public LocalDate getDate() { return selected; }

    public void setDate(LocalDate d) {
        if (d.equals(selected)) return;
        selected = d;
        shown = YearMonth.from(d);
        repaint();
        for (Consumer<LocalDate> l : List.copyOf(listeners)) l.accept(d);
    }

    public void onChange(Consumer<LocalDate> l) { listeners.add(l); }

    /** A day was clicked or Enter pressed (date pickers close on this). */
    void onPick(Consumer<LocalDate> l) { pickListeners.add(l); }

    private void pick() { for (Consumer<LocalDate> l : List.copyOf(pickListeners)) l.accept(selected); }

    private LocalDate gridStart() {
        LocalDate first = shown.atDay(1);
        int offset = Math.floorMod(first.getDayOfWeek().getValue() - firstDay.getValue(), 7);
        return first.minusDays(offset);
    }

    private float left() { return (getWidth() - 7 * CELL) / 2; }

    @Override
    protected Size computePreferredSize() { return new Size(7 * CELL + 16, HEAD + DOW + 6 * CELL + 8); }

    private int cellAt(float x, float y) {
        float gx = x - left(), gy = y - HEAD - DOW;
        if (gx < 0 || gy < 0 || gx >= 7 * CELL || gy >= 6 * CELL) return -1;
        return (int) (gy / CELL) * 7 + (int) (gx / CELL);
    }

    private int navAt(float x, float y) {
        if (y > HEAD) return 0;
        if (x >= left() && x < left() + 28) return -1;
        if (x > left() + 7 * CELL - 28 && x <= left() + 7 * CELL) return 1;
        return 0;
    }

    @Override
    protected void onMouse(MouseEvent e) {
        switch (e.type()) {
            case MOVED, ENTERED -> { hoverCell = cellAt(e.x(), e.y()); hoverNav = navAt(e.x(), e.y()); repaint(); }
            case EXITED -> { hoverCell = -1; hoverNav = 0; repaint(); }
            case PRESSED -> {
                if (!e.isLeft()) return;
                int nav = navAt(e.x(), e.y());
                if (nav != 0) { shown = shown.plusMonths(nav); repaint(); return; }
                int c = cellAt(e.x(), e.y());
                if (c >= 0) { setDate(gridStart().plusDays(c)); pick(); }
            }
            default -> {}
        }
    }

    @Override
    protected void onKey(KeyEvent e) {
        if (!e.isPressed()) return;
        switch (e.key()) {
            case Keys.LEFT -> setDate(selected.minusDays(1));
            case Keys.RIGHT -> setDate(selected.plusDays(1));
            case Keys.UP -> setDate(selected.minusWeeks(1));
            case Keys.DOWN -> setDate(selected.plusWeeks(1));
            case Keys.PAGE_UP -> setDate(e.isShift() ? selected.minusYears(1) : selected.minusMonths(1));
            case Keys.PAGE_DOWN -> setDate(e.isShift() ? selected.plusYears(1) : selected.plusMonths(1));
            case Keys.HOME -> setDate(LocalDate.now());
            case Keys.ENTER, Keys.SPACE -> pick();
            default -> { return; }
        }
        e.consume();
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        float l = left();
        String title = shown.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()) + " " + shown.getYear();
        Style.text(g, Style.bold(), t.text(), title, l + (7 * CELL - Style.textWidth(Style.bold(), title)) / 2, 0, HEAD);
        for (int d : new int[]{-1, 1}) {
            float x = d < 0 ? l + 2 : l + 7 * CELL - 26;
            if (hoverNav == d) g.color(t.controlHover()).fillRoundRect(x, 5, 24, 24, Metrics.SMALL_RADIUS);
            (d < 0 ? Icons.CHEVRON_LEFT : Icons.CHEVRON_RIGHT).paint(g, x + 4, 9, t.text());
        }
        for (int i = 0; i < 7; i++) {
            String n = firstDay.plus(i).getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault());
            n = n.substring(0, Math.min(2, n.length()));
            Style.text(g, Style.small(), t.secondaryText(), n, l + i * CELL + (CELL - Style.textWidth(Style.small(), n)) / 2, HEAD, DOW);
        }
        LocalDate d = gridStart(), today = LocalDate.now();
        for (int c = 0; c < 42; c++, d = d.plusDays(1)) {
            float x = l + (c % 7) * CELL, y = HEAD + DOW + (c / 7) * CELL;
            boolean sel = d.equals(selected), inMonth = d.getMonth() == shown.getMonth();
            float r = CELL / 2 - 2;
            if (sel) g.color(t.accent()).fillCircle(x + CELL / 2, y + CELL / 2, r);
            else if (c == hoverCell) g.color(t.controlHover()).fillCircle(x + CELL / 2, y + CELL / 2, r);
            if (d.equals(today) && !sel) g.color(t.accent()).strokeWidth(1.25f).drawCircle(x + CELL / 2, y + CELL / 2, r - 0.5f);
            String s = Integer.toString(d.getDayOfMonth());
            int fg = sel ? t.onAccent() : inMonth ? t.text() : t.disabledText();
            Style.text(g, sel || d.equals(today) ? Style.bold() : font(), fg, s, x + (CELL - Style.textWidth(font(), s)) / 2, y, CELL);
            if (sel && isFocusVisible()) Style.focusRing(g, t, x + 2, y + 2, CELL - 4, CELL - 4, r);
        }
    }
}
