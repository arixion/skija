package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Skui;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.event.ScrollEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Cancellable;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A scroll bar over the range [0, max] showing a window of size {@code extent} at {@code value}. */
public class ScrollBar extends Component {
    private final Orientation orientation;
    private float value, extent = 1, max = 1;
    private float unitIncrement = 40;
    private final List<Consumer<Float>> listeners = new ArrayList<>();
    private float dragOffset = -1;
    private Cancellable repeat;

    public ScrollBar(Orientation o) { this.orientation = o; }

    public Orientation orientation() { return orientation; }

    public float getValue() { return value; }
    public float getExtent() { return extent; }
    public float getMaximum() { return max; }

    public void setUnitIncrement(float u) { unitIncrement = u; }

    public void setRange(float extent, float max) {
        this.extent = Math.max(0, extent);
        this.max = Math.max(this.extent, max);
        setValue(value);
        repaint();
    }

    public void setValue(float v) {
        v = Math.max(0, Math.min(max - extent, v));
        if (v == value) return;
        value = v;
        for (Consumer<Float> l : List.copyOf(listeners)) l.accept(v);
        repaint();
    }

    public void onChange(Consumer<Float> l) { listeners.add(l); }

    private boolean vertical() { return orientation == Orientation.VERTICAL; }

    private float length() { return vertical() ? getHeight() : getWidth(); }

    private float[] thumb() {
        float len = length() - 4;
        float tl = Math.max(24, len * extent / max);
        float tp = max <= extent ? 0 : (len - tl) * value / (max - extent);
        return new float[]{2 + tp, tl};
    }

    @Override
    protected Size computePreferredSize() { return vertical() ? new Size(Metrics.SCROLLBAR, 48) : new Size(48, Metrics.SCROLLBAR); }

    @Override
    protected void onMouse(MouseEvent e) {
        float p = vertical() ? e.y() : e.x();
        float[] th = thumb();
        switch (e.type()) {
            case PRESSED -> {
                if (!e.isLeft()) return;
                if (p >= th[0] && p <= th[0] + th[1]) dragOffset = p - th[0];
                else {
                    int dir = p < th[0] ? -1 : 1;
                    setValue(value + dir * extent * 0.9f);
                    stopRepeat();
                    repeat = Skui.schedule(350, () -> repeat = Skui.every(50, () -> {
                        float[] t2 = thumb();
                        if ((dir < 0 && p < t2[0]) || (dir > 0 && p > t2[0] + t2[1])) setValue(value + dir * extent * 0.9f);
                        else stopRepeat();
                    }));
                }
                repaint();
            }
            case DRAGGED -> {
                if (dragOffset < 0) return;
                float len = length() - 4;
                float travel = len - th[1];
                if (travel > 0) setValue((p - dragOffset - 2) / travel * (max - extent));
            }
            case RELEASED -> { dragOffset = -1; stopRepeat(); repaint(); }
            case ENTERED, EXITED -> repaint();
            default -> {}
        }
    }

    private void stopRepeat() { if (repeat != null) { repeat.cancel(); repeat = null; } }

    @Override
    protected void onScroll(ScrollEvent e) {
        float d = vertical() ? e.dy() : (e.dx() != 0 ? e.dx() : e.dy());
        if (d == 0) return;
        setValue(value + d * 2.5f);
        e.consume();
    }

    public void scrollByUnits(int n) { setValue(value + n * unitIncrement); }

    @Override
    protected void paint(Graphics g) {
        if (max <= extent) return;
        Theme t = theme();
        float[] th = thumb();
        boolean active = isHovered() || dragOffset >= 0;
        float thick = active ? Metrics.SCROLLBAR - 3 : Metrics.SCROLLBAR - 5;
        int c = active ? t.scrollThumbHover() : t.scrollThumb();
        if (vertical()) {
            float x = getWidth() - thick - 1.5f;
            g.color(c).fillRoundRect(x, th[0], thick, th[1], thick / 2);
        } else {
            float y = getHeight() - thick - 1.5f;
            g.color(c).fillRoundRect(th[0], y, th[1], thick, thick / 2);
        }
    }
}
