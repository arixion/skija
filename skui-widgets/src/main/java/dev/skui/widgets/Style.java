package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.theme.Colors;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.render.Fonts;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontStyle;

/** Shared painting helpers so every widget draws the same compact look from {@link Theme} tokens. */
public final class Style {
    private Style() {}

    public static Font font() { return Fonts.ui(Metrics.FONT_SIZE, FontStyle.NORMAL); }

    public static Font bold() { return Fonts.ui(Metrics.FONT_SIZE, FontStyle.BOLD); }

    public static Font small() { return Fonts.ui(Metrics.SMALL_FONT_SIZE, FontStyle.NORMAL); }

    public static Font heading(float size) { return Fonts.ui(size, FontStyle.BOLD); }

    public static float textWidth(Font f, String s) { return s == null || s.isEmpty() ? 0 : f.measureTextWidth(s); }

    /** Standard push-button style surface: fill + 1px border, reacting to hover/press. */
    public static void controlSurface(Graphics g, Theme t, float w, float h, float r, boolean hover, boolean pressed) {
        int bg = pressed ? t.controlPressed() : hover ? t.controlHover() : t.controlBackground();
        g.color(bg).fillRoundRect(0, 0, w, h, r);
        g.color(t.controlBorder()).strokeWidth(1).drawRoundRect(0.5f, 0.5f, w - 1, h - 1, r - 0.5f);
    }

    /** Text-input style surface; the border turns accent while focused. */
    public static void inputSurface(Graphics g, Theme t, float w, float h, boolean focused, boolean hover) {
        float r = Metrics.RADIUS;
        g.color(t.inputBackground()).fillRoundRect(0, 0, w, h, r);
        if (focused) {
            g.color(t.accent()).strokeWidth(1.5f).drawRoundRect(0.75f, 0.75f, w - 1.5f, h - 1.5f, r - 0.75f);
        } else {
            g.color(hover ? Colors.mix(t.inputBorder(), t.text(), 0.25f) : t.inputBorder()).strokeWidth(1).drawRoundRect(0.5f, 0.5f, w - 1, h - 1, r - 0.5f);
        }
    }

    /** Keyboard focus indicator around a box. */
    public static void focusRing(Graphics g, Theme t, float x, float y, float w, float h, float r) {
        float o = Metrics.FOCUS_WIDTH;
        g.color(t.focusRing()).strokeWidth(o).drawRoundRect(x - o / 2 - 1, y - o / 2 - 1, w + o + 2, h + o + 2, r + o / 2 + 1);
    }

    public static void focusRing(Graphics g, Component c, float r) {
        if (c.isFocusVisible()) focusRing(g, c.theme(), 1, 1, c.getWidth() - 2, c.getHeight() - 2, r);
    }

    public static int textColor(Component c) {
        Theme t = c.theme();
        return c.isEnabledInHierarchy() ? t.text() : t.disabledText();
    }

    /** Draws text vertically centred in [y, y+h]. */
    public static void text(Graphics g, Font f, int color, String s, float x, float y, float h) {
        if (s == null || s.isEmpty()) return;
        g.font(f).color(color);
        g.drawString(s, x, g.centeredBaseline(y, h));
    }

    public static void textClipped(Graphics g, Font f, int color, String s, float x, float y, float h, float maxW) {
        if (s == null || s.isEmpty()) return;
        g.font(f).color(color);
        g.drawStringClipped(s, x, g.centeredBaseline(y, h), maxW);
    }
}
