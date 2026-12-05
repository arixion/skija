package dev.skui.widgets;

import dev.skui.core.Skui;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.event.ScrollEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icons;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Cancellable;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Numeric input with step buttons, arrow keys and wheel; invalid text reverts on blur or Enter. */
public class Spinner extends TextField {
    private static final float BTN = 20;
    private double min, max, value, step;
    private final DecimalFormat format;
    private final List<Consumer<Double>> listeners = new ArrayList<>();
    private int pressedButton; // -1 down, 1 up
    private Cancellable repeat;

    public Spinner(double min, double max, double value, double step) {
        this.min = min;
        this.max = max;
        this.step = step;
        this.format = new DecimalFormat(step == Math.rint(step) ? "0" : "0.0###");
        columns(6);
        this.value = clamp(value);
        setText(format.format(this.value));
        onAction(this::commit);
        addFocusListener(f -> { if (!f) commit(); });
    }

    public double getValue() { return value; }

    public void setValue(double v) {
        v = clamp(v);
        boolean changed = v != value;
        value = v;
        setText(format.format(v));
        setCaretPosition(getText().length());
        if (changed) for (Consumer<Double> l : List.copyOf(listeners)) l.accept(v);
    }

    public void onValueChange(Consumer<Double> l) { listeners.add(l); }

    private double clamp(double v) { return Math.max(min, Math.min(max, v)); }

    private void commit() {
        try {
            setValue(format.parse(getText().trim()).doubleValue());
        } catch (Exception e) {
            setValue(value);
        }
    }

    @Override
    protected String filter(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) if (Character.isDigit(c) || c == '-' || c == '.' || c == ',') sb.append(c);
        return sb.toString();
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
        if (e.is(Keys.UP)) { commit(); setValue(value + step); e.consume(); return; }
        if (e.is(Keys.DOWN)) { commit(); setValue(value - step); e.consume(); return; }
        if (e.is(Keys.PAGE_UP)) { commit(); setValue(value + step * 10); e.consume(); return; }
        if (e.is(Keys.PAGE_DOWN)) { commit(); setValue(value - step * 10); e.consume(); return; }
        super.onKey(e);
    }

    @Override
    protected void onScroll(ScrollEvent e) {
        if (!isFocusOwner() || e.dy() == 0) return;
        setValue(value - Math.signum(e.dy()) * step);
        e.consume();
    }

    @Override
    protected void onMouse(MouseEvent e) {
        boolean inButtons = e.x() >= getWidth() - BTN - 2;
        if (e.type() == MouseEvent.Type.PRESSED && e.isLeft() && inButtons) {
            pressedButton = e.y() < getHeight() / 2 ? 1 : -1;
            commit();
            setValue(value + pressedButton * step);
            repeat = Skui.schedule(400, () -> repeat = Skui.every(60, () -> setValue(value + pressedButton * step)));
            repaint();
            return;
        }
        if (e.type() == MouseEvent.Type.RELEASED && pressedButton != 0) {
            pressedButton = 0;
            if (repeat != null) { repeat.cancel(); repeat = null; }
            repaint();
            return;
        }
        if (pressedButton != 0) return;
        if (!inButtons || e.type() != MouseEvent.Type.PRESSED) super.onMouse(e);
        if (e.type() == MouseEvent.Type.MOVED || e.type() == MouseEvent.Type.EXITED) repaint();
    }

    @Override
    protected void paint(Graphics g) {
        super.paint(g);
        Theme t = theme();
        float x = getWidth() - BTN - 1, h = getHeight();
        g.color(t.inputBorder()).fillRect(x, 4, 1, h - 8);
        if (pressedButton != 0) {
            g.color(t.controlPressed()).fillRect(x + 1, pressedButton > 0 ? 1.5f : h / 2, BTN - 1.5f, h / 2 - 1.5f);
        }
        int fg = isEnabledInHierarchy() ? t.secondaryText() : t.disabledText();
        int save = g.save();
        g.translate(x + 2, h / 2 - 15);
        Icons.CHEVRON_UP.paint(g, 0, 2, fg);
        g.restore(save);
        save = g.save();
        g.translate(x + 2, h / 2 - 1);
        Icons.CHEVRON_DOWN.paint(g, 0, 0, fg);
        g.restore(save);
    }
}
