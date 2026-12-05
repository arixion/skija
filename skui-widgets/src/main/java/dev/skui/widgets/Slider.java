package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.event.ScrollEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Picks a value in [min, max] by dragging a knob; optional tick marks and snapping. */
public class Slider extends Component {
    private static final float KNOB = 8, TRACK = 4;
    private final Orientation orientation;
    private double min, max, value, step;
    private int ticks;
    private boolean dragging;
    private final List<Consumer<Double>> listeners = new ArrayList<>();

    public Slider(double min, double max, double value) { this(Orientation.HORIZONTAL, min, max, value); }

    public Slider(Orientation o, double min, double max, double value) {
        this.orientation = o;
        this.min = min;
        this.max = max;
        this.value = clamp(value);
        setFocusable(true);
    }

    public double getValue() { return value; }

    public void setValue(double v) {
        v = clamp(step > 0 ? min + Math.round((v - min) / step) * step : v);
        if (v == value) return;
        value = v;
        for (Consumer<Double> l : List.copyOf(listeners)) l.accept(v);
        repaint();
    }

    public Slider step(double s) { step = s; setValue(value); return this; }

    /** Draws {@code n} evenly spaced tick marks. */
    public Slider ticks(int n) { ticks = n; repaint(); return this; }

    public void onChange(Consumer<Double> l) { listeners.add(l); }

    private double clamp(double v) { return Math.max(min, Math.min(max, v)); }

    private boolean vertical() { return orientation == Orientation.VERTICAL; }

    private float len() { return (vertical() ? getHeight() : getWidth()) - 2 * KNOB - 2; }

    private float pos() { return (float) (KNOB + 1 + (max == min ? 0 : (value - min) / (max - min)) * len()); }

    @Override
    protected Size computePreferredSize() { return vertical() ? new Size(24, 160) : new Size(160, 24); }

    @Override
    protected void onMouse(MouseEvent e) {
        switch (e.type()) {
            case PRESSED -> { if (e.isLeft()) { dragging = true; drag(e); } }
            case DRAGGED -> { if (dragging) drag(e); }
            case RELEASED -> { dragging = false; repaint(); }
            case ENTERED, EXITED -> repaint();
            default -> {}
        }
    }

    private void drag(MouseEvent e) {
        float p = vertical() ? getHeight() - e.y() : e.x();
        setValue(min + (p - KNOB - 1) / len() * (max - min));
    }

    private double keyStep() { return step > 0 ? step : (max - min) / 100; }

    @Override
    protected void onKey(KeyEvent e) {
        if (!e.isPressed()) return;
        switch (e.key()) {
            case Keys.RIGHT, Keys.UP -> setValue(value + keyStep());
            case Keys.LEFT, Keys.DOWN -> setValue(value - keyStep());
            case Keys.PAGE_UP -> setValue(value + (max - min) / 10);
            case Keys.PAGE_DOWN -> setValue(value - (max - min) / 10);
            case Keys.HOME -> setValue(min);
            case Keys.END -> setValue(max);
            default -> { return; }
        }
        e.consume();
    }

    @Override
    protected void onScroll(ScrollEvent e) {
        if (!isFocusOwner()) return;
        setValue(value - Math.signum(e.dy()) * keyStep());
        e.consume();
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        float p = pos();
        float c = (vertical() ? getWidth() : getHeight()) / 2;
        int fill = isEnabledInHierarchy() ? t.accent() : t.disabledText();
        if (!vertical()) {
            g.color(t.trackBackground()).fillRoundRect(KNOB, c - TRACK / 2, getWidth() - 2 * KNOB, TRACK, TRACK / 2);
            g.color(fill).fillRoundRect(KNOB, c - TRACK / 2, p - KNOB, TRACK, TRACK / 2);
            for (int i = 0; i < ticks; i++) {
                float x = KNOB + 1 + len() * i / Math.max(1, ticks - 1);
                g.color(t.secondaryText()).fillRect(x - 0.5f, c + 8, 1, 4);
            }
        } else {
            float y = getHeight() - p;
            g.color(t.trackBackground()).fillRoundRect(c - TRACK / 2, KNOB, TRACK, getHeight() - 2 * KNOB, TRACK / 2);
            g.color(fill).fillRoundRect(c - TRACK / 2, y, TRACK, getHeight() - KNOB - y, TRACK / 2);
        }
        float kx = vertical() ? c : p, ky = vertical() ? getHeight() - p : c;
        float r = KNOB + (dragging ? 1 : isHovered() ? 0.5f : 0);
        g.color(0x33000000).fillCircle(kx, ky + 0.75f, r);
        g.color(0xFFFFFFFF).fillCircle(kx, ky, r);
        g.color(t.controlBorder()).strokeWidth(1).drawCircle(kx, ky, r - 0.5f);
        if (isFocusVisible()) Style.focusRing(g, t, kx - r, ky - r, 2 * r, 2 * r, r);
    }
}
