package dev.skui.widgets;

import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.theme.Colors;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Font;

/** Push button. Variants: {@link Kind#DEFAULT}, {@link Kind#PRIMARY} (accent), {@link Kind#FLAT} (toolbar), {@link Kind#DANGER}. */
public class Button extends AbstractButton {
    public enum Kind { DEFAULT, PRIMARY, FLAT, DANGER }

    private Kind kind = Kind.DEFAULT;

    public Button(String text) { super(text, null); }

    public Button(String text, Runnable action) { this(text); onAction(action); }

    public Button(Icon icon) { super("", icon); }

    public Button(String text, Icon icon) { super(text, icon); }

    public Button kind(Kind k) { kind = k; repaint(); return this; }

    public Kind kind() { return kind; }

    public static Button primary(String text, Runnable action) { return new Button(text, action).kind(Kind.PRIMARY); }

    public static Button flat(Icon icon, String tooltip, Runnable action) {
        Button b = new Button(icon).kind(Kind.FLAT);
        b.setTooltip(tooltip);
        if (action != null) b.onAction(action);
        return b;
    }

    @Override
    protected Size computePreferredSize() {
        Font f = font();
        float tw = Style.textWidth(f, getText());
        Icon ic = getIcon();
        float iw = ic == null ? 0 : ic.width() + (tw > 0 ? 6 : 0);
        float padX = tw > 0 ? 14 : 6;
        return new Size((float) Math.ceil(tw + iw + 2 * padX), Metrics.CONTROL_HEIGHT);
    }

    /** Whether the button's state colours an accent/danger fill. */
    private int[] colors(Theme t) {
        boolean armed = isArmed(), hover = isHovered() || isSelected();
        return switch (kind) {
            case PRIMARY -> new int[]{armed ? t.accentPressed() : hover ? t.accentHover() : t.accent(), t.onAccent()};
            case DANGER -> new int[]{armed ? Colors.mix(t.danger(), 0xFF000000, 0.2f) : hover ? Colors.mix(t.danger(), 0xFF000000, 0.1f) : t.danger(), 0xFFFFFFFF};
            default -> new int[]{0, t.text()};
        };
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        float w = getWidth(), h = getHeight(), r = Metrics.RADIUS;
        int[] c = colors(t);
        int fg = c[1];
        switch (kind) {
            case PRIMARY, DANGER -> g.color(c[0]).fillRoundRect(0, 0, w, h, r);
            case FLAT -> {
                boolean armed = isArmed();
                if (armed || isHovered() || isSelected()) g.color(armed ? t.controlPressed() : isSelected() ? t.controlPressed() : t.controlHover()).fillRoundRect(0, 0, w, h, r);
            }
            default -> Style.controlSurface(g, t, w, h, r, isHovered(), isArmed());
        }
        if (!isEnabledInHierarchy() && kind != Kind.PRIMARY && kind != Kind.DANGER) fg = t.disabledText();
        Font f = font();
        String text = getText();
        Icon ic = getIcon();
        float tw = Style.textWidth(f, text);
        float iw = ic == null ? 0 : ic.width() + (tw > 0 ? 6 : 0);
        float x = (w - tw - iw) / 2;
        if (ic != null) ic.paint(g, x, (h - ic.height()) / 2, fg);
        Style.text(g, f, fg, text, x + iw, 0, h);
        Style.focusRing(g, this, r);
    }
}
