package dev.skui.core.icon;

import dev.skui.render.Graphics;

/** Built-in 16×16 line icons drawn with vectors, so they follow theme colours and scale crisply. */
public final class Icons {
    private Icons() {}

    @FunctionalInterface
    private interface Glyph { void draw(Graphics g, float x, float y); }

    private static Icon glyph(Glyph glyph) {
        return new Icon() {
            @Override public float width() { return 16; }
            @Override public float height() { return 16; }
            @Override public void paint(Graphics g, float x, float y, int color) {
                g.color(color).strokeWidth(1.5f);
                glyph.draw(g, x, y);
            }
        };
    }

    public static final Icon CHECK = glyph((g, x, y) -> g.drawPolyline(x + 3.5f, y + 8.5f, x + 6.5f, y + 11.5f, x + 12.5f, y + 4.5f));
    public static final Icon CHEVRON_DOWN = glyph((g, x, y) -> g.drawPolyline(x + 4, y + 6, x + 8, y + 10, x + 12, y + 6));
    public static final Icon CHEVRON_UP = glyph((g, x, y) -> g.drawPolyline(x + 4, y + 10, x + 8, y + 6, x + 12, y + 10));
    public static final Icon CHEVRON_RIGHT = glyph((g, x, y) -> g.drawPolyline(x + 6, y + 4, x + 10, y + 8, x + 6, y + 12));
    public static final Icon CHEVRON_LEFT = glyph((g, x, y) -> g.drawPolyline(x + 10, y + 4, x + 6, y + 8, x + 10, y + 12));
    public static final Icon CLOSE = glyph((g, x, y) -> { g.drawLine(x + 4.5f, y + 4.5f, x + 11.5f, y + 11.5f); g.drawLine(x + 4.5f, y + 11.5f, x + 11.5f, y + 4.5f); });
    public static final Icon PLUS = glyph((g, x, y) -> { g.drawLine(x + 8, y + 3.5f, x + 8, y + 12.5f); g.drawLine(x + 3.5f, y + 8, x + 12.5f, y + 8); });
    public static final Icon MINUS = glyph((g, x, y) -> g.drawLine(x + 3.5f, y + 8, x + 12.5f, y + 8));
    public static final Icon MENU = glyph((g, x, y) -> { g.drawLine(x + 3, y + 4.5f, x + 13, y + 4.5f); g.drawLine(x + 3, y + 8, x + 13, y + 8); g.drawLine(x + 3, y + 11.5f, x + 13, y + 11.5f); });
    public static final Icon SEARCH = glyph((g, x, y) -> { g.drawCircle(x + 7, y + 7, 4); g.drawLine(x + 10, y + 10, x + 13.5f, y + 13.5f); });
    public static final Icon ARROW_UP = glyph((g, x, y) -> { g.drawLine(x + 8, y + 13, x + 8, y + 3.5f); g.drawPolyline(x + 4, y + 7.5f, x + 8, y + 3.5f, x + 12, y + 7.5f); });
    public static final Icon ARROW_LEFT = glyph((g, x, y) -> { g.drawLine(x + 13, y + 8, x + 3.5f, y + 8); g.drawPolyline(x + 7.5f, y + 4, x + 3.5f, y + 8, x + 7.5f, y + 12); });
    public static final Icon ARROW_RIGHT = glyph((g, x, y) -> { g.drawLine(x + 3, y + 8, x + 12.5f, y + 8); g.drawPolyline(x + 8.5f, y + 4, x + 12.5f, y + 8, x + 8.5f, y + 12); });
    public static final Icon REFRESH = glyph((g, x, y) -> { g.drawPolyline(x + 12.5f, y + 5, x + 11, y + 3.8f, x + 8, y + 3, x + 5, y + 4, x + 3.5f, y + 6.5f, x + 3.3f, y + 9.5f, x + 5, y + 12, x + 8, y + 13, x + 11, y + 12, x + 12.7f, y + 9.5f); g.drawPolyline(x + 12.5f, y + 2, x + 12.5f, y + 5.2f, x + 9.3f, y + 5.2f); });
    public static final Icon FILE = glyph((g, x, y) -> { g.drawPolyline(x + 4, y + 2.5f, x + 9.5f, y + 2.5f, x + 12.5f, y + 5.5f, x + 12.5f, y + 13.5f, x + 4, y + 13.5f, x + 4, y + 2.5f); g.drawPolyline(x + 9.5f, y + 2.5f, x + 9.5f, y + 5.5f, x + 12.5f, y + 5.5f); });
    public static final Icon FOLDER = glyph((g, x, y) -> g.drawPolyline(x + 2.5f, y + 4, x + 6.5f, y + 4, x + 8, y + 5.5f, x + 13.5f, y + 5.5f, x + 13.5f, y + 12.5f, x + 2.5f, y + 12.5f, x + 2.5f, y + 4));
    public static final Icon NEW = glyph((g, x, y) -> { g.drawPolyline(x + 4, y + 2.5f, x + 9.5f, y + 2.5f, x + 12.5f, y + 5.5f, x + 12.5f, y + 13.5f, x + 4, y + 13.5f, x + 4, y + 2.5f); g.drawLine(x + 8.25f, y + 7, x + 8.25f, y + 11); g.drawLine(x + 6.25f, y + 9, x + 10.25f, y + 9); });
    public static final Icon SAVE = glyph((g, x, y) -> { g.drawPolyline(x + 3, y + 3, x + 11, y + 3, x + 13, y + 5, x + 13, y + 13, x + 3, y + 13, x + 3, y + 3); g.drawPolyline(x + 5.5f, y + 3, x + 5.5f, y + 6, x + 10, y + 6, x + 10, y + 3); g.drawRect(x + 5.5f, y + 9, 5, 4); });
    /** Open in the browser: a box with an arrow leaving its top-right corner. */
    public static final Icon EXTERNAL_LINK = glyph((g, x, y) -> { g.drawPolyline(x + 7, y + 3.5f, x + 3.5f, y + 3.5f, x + 3.5f, y + 12.5f, x + 12.5f, y + 12.5f, x + 12.5f, y + 9); g.drawLine(x + 7.5f, y + 8.5f, x + 13, y + 3); g.drawPolyline(x + 9.5f, y + 3, x + 13, y + 3, x + 13, y + 6.5f); });
    public static final Icon COPY = glyph((g, x, y) -> { g.drawRoundRect(x + 5.5f, y + 5.5f, 8, 8, 1.5f); g.drawPolyline(x + 3.5f, y + 10.5f, x + 2.5f, y + 10.5f, x + 2.5f, y + 2.5f, x + 10.5f, y + 2.5f, x + 10.5f, y + 3.5f); });
    public static final Icon CUT = glyph((g, x, y) -> { g.drawCircle(x + 5, y + 11.5f, 2); g.drawCircle(x + 11, y + 11.5f, 2); g.drawLine(x + 6.3f, y + 10, x + 11.5f, y + 2.5f); g.drawLine(x + 9.7f, y + 10, x + 4.5f, y + 2.5f); });
    public static final Icon PASTE = glyph((g, x, y) -> { g.drawRoundRect(x + 3.5f, y + 3.5f, 9, 10, 1.5f); g.drawRoundRect(x + 6, y + 2, 4, 3, 1); });
    public static final Icon UNDO = glyph((g, x, y) -> { g.drawPolyline(x + 3.5f, y + 4, x + 3.5f, y + 7.5f, x + 7, y + 7.5f); g.drawPolyline(x + 3.7f, y + 7.3f, x + 6, y + 5.2f, x + 9, y + 4.8f, x + 11.8f, y + 6.3f, x + 12.8f, y + 9, x + 11.8f, y + 11.6f, x + 9.5f, y + 12.8f); });
    public static final Icon REDO = glyph((g, x, y) -> { g.drawPolyline(x + 12.5f, y + 4, x + 12.5f, y + 7.5f, x + 9, y + 7.5f); g.drawPolyline(x + 12.3f, y + 7.3f, x + 10, y + 5.2f, x + 7, y + 4.8f, x + 4.2f, y + 6.3f, x + 3.2f, y + 9, x + 4.2f, y + 11.6f, x + 6.5f, y + 12.8f); });
    public static final Icon SETTINGS = glyph((g, x, y) -> { g.drawCircle(x + 8, y + 8, 2.2f); g.drawCircle(x + 8, y + 8, 5); for (int i = 0; i < 8; i++) { double a = Math.PI / 4 * i; g.drawLine(x + 8 + (float) Math.cos(a) * 5, y + 8 + (float) Math.sin(a) * 5, x + 8 + (float) Math.cos(a) * 6.8f, y + 8 + (float) Math.sin(a) * 6.8f); } });
    public static final Icon CALENDAR = glyph((g, x, y) -> { g.drawRoundRect(x + 2.5f, y + 3.5f, 11, 10, 1.5f); g.drawLine(x + 2.5f, y + 6.5f, x + 13.5f, y + 6.5f); g.drawLine(x + 5.5f, y + 2, x + 5.5f, y + 4.5f); g.drawLine(x + 10.5f, y + 2, x + 10.5f, y + 4.5f); });
    public static final Icon INFO = glyph((g, x, y) -> { g.drawCircle(x + 8, y + 8, 6); g.drawLine(x + 8, y + 7.5f, x + 8, y + 11.5f); g.fillCircle(x + 8, y + 5, 0.9f); });
    public static final Icon WARNING = glyph((g, x, y) -> { g.drawPolyline(x + 8, y + 2.5f, x + 14, y + 13, x + 2, y + 13, x + 8, y + 2.5f); g.drawLine(x + 8, y + 6.5f, x + 8, y + 9.5f); g.fillCircle(x + 8, y + 11.3f, 0.8f); });
    public static final Icon ERROR = glyph((g, x, y) -> { g.drawCircle(x + 8, y + 8, 6); g.drawLine(x + 5.5f, y + 5.5f, x + 10.5f, y + 10.5f); g.drawLine(x + 5.5f, y + 10.5f, x + 10.5f, y + 5.5f); });
    public static final Icon QUESTION = glyph((g, x, y) -> { g.drawCircle(x + 8, y + 8, 6); g.drawPolyline(x + 6, y + 6.3f, x + 6.6f, y + 5, x + 8, y + 4.5f, x + 9.5f, y + 5.1f, x + 10, y + 6.4f, x + 9.3f, y + 7.6f, x + 8, y + 8.4f, x + 8, y + 9.6f); g.fillCircle(x + 8, y + 11.6f, 0.8f); });
    public static final Icon STAR = glyph((g, x, y) -> { float[] p = new float[22]; for (int i = 0; i <= 10; i++) { double a = -Math.PI / 2 + Math.PI / 5 * i; float r = i % 2 == 0 ? 6 : 2.6f; p[2 * i] = x + 8 + (float) Math.cos(a) * r; p[2 * i + 1] = y + 8.5f + (float) Math.sin(a) * r; } g.drawPolyline(p); });
    public static final Icon HOME = glyph((g, x, y) -> { g.drawPolyline(x + 2.5f, y + 8, x + 8, y + 3, x + 13.5f, y + 8); g.drawPolyline(x + 4, y + 7, x + 4, y + 13, x + 12, y + 13, x + 12, y + 7); });
    public static final Icon TRASH = glyph((g, x, y) -> { g.drawLine(x + 2.5f, y + 4.5f, x + 13.5f, y + 4.5f); g.drawPolyline(x + 4, y + 4.5f, x + 5, y + 13.5f, x + 11, y + 13.5f, x + 12, y + 4.5f); g.drawPolyline(x + 6, y + 4.5f, x + 6.5f, y + 2.5f, x + 9.5f, y + 2.5f, x + 10, y + 4.5f); });
    public static final Icon PLAY = glyph((g, x, y) -> g.drawPolyline(x + 5, y + 3.5f, x + 12.5f, y + 8, x + 5, y + 12.5f, x + 5, y + 3.5f));
    public static final Icon STOP = glyph((g, x, y) -> g.drawRoundRect(x + 4, y + 4, 8, 8, 1.5f));
    public static final Icon CLOCK = glyph((g, x, y) -> { g.drawCircle(x + 8, y + 8, 6); g.drawPolyline(x + 8, y + 4.5f, x + 8, y + 8, x + 10.5f, y + 9.5f); });
    public static final Icon ARCHIVE = glyph((g, x, y) -> { g.drawRoundRect(x + 2.5f, y + 3, 11, 3.5f, 1); g.drawPolyline(x + 3.5f, y + 6.5f, x + 3.5f, y + 13, x + 12.5f, y + 13, x + 12.5f, y + 6.5f); g.drawLine(x + 6.5f, y + 9, x + 9.5f, y + 9); });
    /** A window with an empty side pane: the sidebar is hidden (click to show it). */
    public static final Icon SIDEBAR = glyph((g, x, y) -> { g.drawRoundRect(x + 2, y + 3, 12, 10, 2); g.drawLine(x + 6.5f, y + 3, x + 6.5f, y + 13); });
    /** A window with a filled side pane: the sidebar is shown (click to hide it). */
    public static final Icon SIDEBAR_OPEN = glyph((g, x, y) -> {
        g.drawRoundRect(x + 2, y + 3, 12, 10, 2);
        g.fillRoundRect(x + 2, y + 3, 4.5f, 10, 2);
        g.fillRect(x + 4.5f, y + 3, 2, 10);
    });
    public static final Icon DOT = new Icon() {
        @Override public float width() { return 16; }
        @Override public float height() { return 16; }
        @Override public void paint(Graphics g, float x, float y, int color) { g.color(color).fillCircle(x + 8, y + 8, 3); }
    };
}
