package dev.skui.widgets;

import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icons;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.render.Graphics;

/** Check box with an optional third, "indeterminate" state (for "select all" style parents). */
public class CheckBox extends AbstractButton {
    private boolean indeterminate;

    public CheckBox(String text) { super(text, null); }

    public CheckBox(String text, boolean selected) { this(text); setSelected(selected); }

    public boolean isIndeterminate() { return indeterminate; }

    public void setIndeterminate(boolean i) { indeterminate = i; repaint(); }

    @Override
    protected void toggle() {
        indeterminate = false;
        setSelected(!isSelected());
    }

    @Override
    protected Size computePreferredSize() {
        float tw = Style.textWidth(font(), getText());
        return new Size((float) Math.ceil(Metrics.CHECK_SIZE + (tw > 0 ? 8 + tw : 0)) + 2, Metrics.CONTROL_HEIGHT - 4);
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        float s = Metrics.CHECK_SIZE, y = (getHeight() - s) / 2, x = 1;
        boolean on = isSelected() || indeterminate;
        if (on) {
            g.color(isArmed() ? t.accentPressed() : isHovered() ? t.accentHover() : t.accent()).fillRoundRect(x, y, s, s, Metrics.SMALL_RADIUS);
            if (indeterminate) {
                g.color(t.onAccent()).strokeWidth(2).drawLine(x + 4, y + s / 2, x + s - 4, y + s / 2);
            } else {
                Icons.CHECK.paint(g, x, y, t.onAccent());
                g.strokeWidth(2).drawPolyline(x + 3.5f, y + 8.5f, x + 6.5f, y + 11.5f, x + 12.5f, y + 4.5f);
            }
        } else {
            g.color(isArmed() ? t.controlPressed() : t.inputBackground()).fillRoundRect(x, y, s, s, Metrics.SMALL_RADIUS);
            g.color(isHovered() ? t.accent() : t.inputBorder()).strokeWidth(1).drawRoundRect(x + 0.5f, y + 0.5f, s - 1, s - 1, Metrics.SMALL_RADIUS);
        }
        if (isFocusVisible()) Style.focusRing(g, t, x, y, s, s, Metrics.SMALL_RADIUS);
        Style.text(g, font(), Style.textColor(this), getText(), x + s + 8, 0, getHeight());
    }
}
