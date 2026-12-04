package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.event.KeyStroke;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.render.Graphics;

/** Base of rows inside menus: text, optional icon, accelerator hint, hover/keyboard arming. */
public abstract class MenuElement extends Component {
    private String text;
    private Icon icon;
    KeyStroke accelerator;

    protected MenuElement(String text, Icon icon) {
        this.text = text;
        this.icon = icon;
    }

    public String getText() { return text; }
    public void setText(String t) { text = t; revalidate(); }
    public Icon getIcon() { return icon; }
    public void setIcon(Icon i) { icon = i; repaint(); }
    public KeyStroke getAccelerator() { return accelerator; }

    MenuPanel panel() { return getParent() instanceof MenuPanel p ? p : null; }

    boolean isArmed() { MenuPanel p = panel(); return p != null && p.armed == this; }

    /** Performs the item's action. */
    abstract void activate();

    /** Draws a check/radio/icon in the leading column. */
    protected void paintLeading(Graphics g, Theme t, float x, float cy, int fg) {
        if (icon != null) icon.paint(g, x, cy - icon.height() / 2, fg);
    }

    protected boolean hasSubmenu() { return false; }

    @Override
    protected Size computePreferredSize() {
        float w = 30 + Style.textWidth(font(), text) + 24;
        if (accelerator != null) w += Style.textWidth(Style.small(), accelerator.toString()) + 24;
        if (hasSubmenu()) w += 12;
        return new Size((float) Math.ceil(w), Metrics.MENU_ITEM_HEIGHT);
    }

    @Override
    protected void onMouse(MouseEvent e) {
        MenuPanel p = panel();
        if (p == null) return;
        switch (e.type()) {
            case ENTERED, MOVED -> p.arm(this, false);
            case CLICKED -> { if (e.isLeft() && isEnabledInHierarchy()) activate(); }
            default -> {}
        }
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        float h = getHeight();
        boolean armed = isArmed() && isEnabledInHierarchy();
        if (armed) g.color(t.accent()).fillRoundRect(4, 1, getWidth() - 8, h - 2, Metrics.SMALL_RADIUS);
        int fg = !isEnabledInHierarchy() ? t.disabledText() : armed ? t.onAccent() : t.text();
        paintLeading(g, t, 10, h / 2, fg);
        Style.text(g, font(), fg, text, 32, 0, h);
        if (accelerator != null) {
            String a = accelerator.toString();
            float aw = Style.textWidth(Style.small(), a);
            Style.text(g, Style.small(), armed ? t.onAccent() : t.secondaryText(), a, getWidth() - 14 - aw - (hasSubmenu() ? 12 : 0), 0, h);
        }
        if (hasSubmenu()) dev.skui.core.icon.Icons.CHEVRON_RIGHT.paint(g, getWidth() - 22, h / 2 - 8, fg);
    }
}
