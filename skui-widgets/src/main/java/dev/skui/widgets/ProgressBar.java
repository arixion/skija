package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Skui;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Cancellable;
import dev.skui.render.Graphics;

/** Shows progress in [0, 1], or an animated sweep when indeterminate. */
public class ProgressBar extends Component {
    private static final float H = 6;
    private double value;
    private boolean indeterminate;
    private float phase;
    private Cancellable anim;

    public ProgressBar() {}

    public ProgressBar(double value) { this.value = value; }

    public double getValue() { return value; }

    public void setValue(double v) { value = Math.max(0, Math.min(1, v)); repaint(); }

    public boolean isIndeterminate() { return indeterminate; }

    public void setIndeterminate(boolean b) {
        indeterminate = b;
        updateAnimation();
        repaint();
    }

    private void updateAnimation() {
        boolean want = indeterminate && getRootPane() != null;
        if (want && anim == null) anim = Skui.every(16, () -> { phase = (phase + 0.012f) % 1f; repaint(); });
        else if (!want && anim != null) { anim.cancel(); anim = null; }
    }

    @Override protected void addNotify() { updateAnimation(); }

    @Override protected void removeNotify() { if (anim != null) { anim.cancel(); anim = null; } }

    @Override
    protected Size computePreferredSize() { return new Size(160, 12); }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        float y = (getHeight() - H) / 2, w = getWidth();
        g.color(t.trackBackground()).fillRoundRect(0, y, w, H, H / 2);
        int save = g.save();
        g.clipRoundRect(0, y, w, H, H / 2);
        if (indeterminate) {
            float seg = w * 0.3f;
            float x = -seg + (w + seg) * phase;
            g.color(t.accent()).fillRoundRect(x, y, seg, H, H / 2);
        } else if (value > 0) {
            g.color(t.accent()).fillRoundRect(0, y, (float) (w * value), H, H / 2);
        }
        g.restore(save);
    }
}
