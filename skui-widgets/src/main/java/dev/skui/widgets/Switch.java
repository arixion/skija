package dev.skui.widgets;

import dev.skui.core.Skui;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Colors;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Cancellable;
import dev.skui.render.Graphics;

/** On/off switch with an animated knob, optionally with a trailing label. */
public class Switch extends AbstractButton {
    private static final float W = 34, H = 18;
    private float pos; // 0 = off, 1 = on (animated)
    private Cancellable anim;

    public Switch() { this(""); }

    public Switch(String text) {
        super(text, null);
        onChange(on -> animate());
    }

    public Switch(String text, boolean on) { this(text); setSelected(on); pos = on ? 1 : 0; }

    @Override
    protected void toggle() { setSelected(!isSelected()); }

    private void animate() {
        if (getRootPane() == null) { pos = isSelected() ? 1 : 0; return; }
        if (anim != null) anim.cancel();
        anim = Skui.every(16, () -> {
            float target = isSelected() ? 1 : 0;
            pos += Math.signum(target - pos) * 0.2f;
            if (Math.abs(pos - target) < 0.2f) { pos = target; anim.cancel(); anim = null; }
            repaint();
        });
    }

    @Override
    protected Size computePreferredSize() {
        float tw = Style.textWidth(font(), getText());
        return new Size((float) Math.ceil(W + (tw > 0 ? 8 + tw : 0)) + 2, 24);
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        float y = (getHeight() - H) / 2, x = 1;
        int off = isHovered() ? Colors.mix(t.trackBackground(), t.text(), 0.12f) : t.trackBackground();
        int on = isHovered() ? t.accentHover() : t.accent();
        g.color(Colors.mix(off, on, pos)).fillRoundRect(x, y, W, H, H / 2);
        float kx = x + H / 2 + pos * (W - H);
        g.color(0x30000000).fillCircle(kx, y + H / 2 + 0.75f, H / 2 - 2);
        g.color(0xFFFFFFFF).fillCircle(kx, y + H / 2, H / 2 - 2);
        if (isFocusVisible()) Style.focusRing(g, t, x, y, W, H, H / 2);
        Style.text(g, font(), Style.textColor(this), getText(), x + W + 8, 0, getHeight());
    }
}
