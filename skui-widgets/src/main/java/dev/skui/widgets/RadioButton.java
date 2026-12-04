package dev.skui.widgets;

import dev.skui.core.event.KeyEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;

/** One choice of several; put radio buttons in a {@link ButtonGroup}. Arrow keys move the selection. */
public class RadioButton extends AbstractButton {
    public RadioButton(String text) { super(text, null); }

    public RadioButton(String text, ButtonGroup group) { this(text); group.add(this); }

    @Override
    protected void toggle() { setSelected(true); }

    @Override
    protected void onKey(KeyEvent e) {
        if (group != null && e.isPressed()) {
            int k = e.key();
            if (k == Keys.DOWN || k == Keys.RIGHT) { group.step(this, 1); e.consume(); return; }
            if (k == Keys.UP || k == Keys.LEFT) { group.step(this, -1); e.consume(); return; }
        }
        super.onKey(e);
    }

    @Override
    protected Size computePreferredSize() {
        float tw = Style.textWidth(font(), getText());
        return new Size((float) Math.ceil(Metrics.CHECK_SIZE + (tw > 0 ? 8 + tw : 0)) + 2, Metrics.CONTROL_HEIGHT - 4);
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        float s = Metrics.CHECK_SIZE, cx = 1 + s / 2, cy = getHeight() / 2;
        if (isSelected()) {
            g.color(isArmed() ? t.accentPressed() : isHovered() ? t.accentHover() : t.accent()).fillCircle(cx, cy, s / 2);
            g.color(t.onAccent()).fillCircle(cx, cy, 3.2f);
        } else {
            g.color(isArmed() ? t.controlPressed() : t.inputBackground()).fillCircle(cx, cy, s / 2);
            g.color(isHovered() ? t.accent() : t.inputBorder()).strokeWidth(1).drawCircle(cx, cy, s / 2 - 0.5f);
        }
        if (isFocusVisible()) Style.focusRing(g, t, 1, cy - s / 2, s, s, s / 2);
        Style.text(g, font(), Style.textColor(this), getText(), 1 + s + 8, 0, getHeight());
    }
}
