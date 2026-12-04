package dev.skui.core.theme;

/** Compact sizing used by every Skui control (logical px). */
public final class Metrics {
    private Metrics() {}

    public static final float FONT_SIZE = 14f;
    public static final float SMALL_FONT_SIZE = 12.5f;
    public static final float CONTROL_HEIGHT = 28f;
    public static final float SMALL_CONTROL_HEIGHT = 22f;
    public static final float RADIUS = 6f;
    public static final float SMALL_RADIUS = 4f;
    public static final float PAD_X = 10f;
    public static final float GAP = 8f;
    public static final float ROW_HEIGHT = 28f;
    public static final float MENU_ITEM_HEIGHT = 28f;
    public static final float CHECK_SIZE = 16f;
    public static final float SCROLLBAR = 10f;
    public static final float FOCUS_WIDTH = 2f;
    public static final float ICON_SIZE = 16f;

    /** Default UI scale: everything (text, controls, title bar) is drawn this much larger than its logical size. */
    public static final float DEFAULT_UI_SCALE = 1.1f;

    private static volatile float uiScale = initialScale();

    private static float initialScale() {
        try {
            float s = Float.parseFloat(System.getProperty("skui.scale", String.valueOf(DEFAULT_UI_SCALE)));
            return s >= 0.5f && s <= 4f ? s : DEFAULT_UI_SCALE;
        } catch (NumberFormatException e) {
            return DEFAULT_UI_SCALE;
        }
    }

    /** Current UI scale for new windows ({@code -Dskui.scale=1.25} overrides the default). */
    public static float uiScale() { return uiScale; }

    public static void setUiScale(float s) { uiScale = Math.max(0.5f, Math.min(4f, s)); }
}
