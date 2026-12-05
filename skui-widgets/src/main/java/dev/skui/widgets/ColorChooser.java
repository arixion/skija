package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Dialog;
import dev.skui.core.Window;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;
import dev.skui.core.layout.BorderLayout;
import dev.skui.core.layout.GridLayout;
import dev.skui.core.Spacer;
import dev.skui.core.theme.Metrics;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.Shader;
import io.github.humbleui.types.Rect;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Colour picker panel: saturation/value square, hue strip, alpha strip, hex field and swatches. Use it inline or
 * through {@link #showDialog}.
 */
public class ColorChooser extends Panel {
    private static final int[] SWATCHES = {
            0xFFE01B24, 0xFFFF7800, 0xFFF6D32D, 0xFF33D17A, 0xFF2EC27E, 0xFF3584E4, 0xFF1C71D8, 0xFF9141AC,
            0xFFC061CB, 0xFF865E3C, 0xFF000000, 0xFF5E5C64, 0xFF9A9996, 0xFFDEDDDA, 0xFFFFFFFF, 0x00000000};

    private float h, s, v, a = 1;
    private final List<Consumer<Integer>> listeners = new ArrayList<>();
    private final TextField hex = new TextField("", 9);
    private final Preview preview = new Preview();

    public ColorChooser(int argb) {
        super(new BorderLayout(10, 10));
        setColor(argb);
        Panel left = Panel.row(8, new SVSquare(), new Strip(true), new Strip(false));
        add(left, BorderLayout.CENTER);
        Panel swatches = new Panel(new GridLayout(2, 8, 4, 4));
        for (int c : SWATCHES) swatches.add(new Swatch(c));
        hex.onAction(this::parseHex);
        hex.addFocusListener(f -> { if (!f) parseHex(); });
        Panel right = Panel.column(8, preview, new Label("Hex"), hex, Spacer.glue());
        add(right, BorderLayout.EAST);
        add(swatches, BorderLayout.SOUTH);
        syncHex();
    }

    public int getColor() {
        int rgb = dev.skui.core.theme.Colors.hsbToRgb(h, s, v) & 0xFFFFFF;
        return (Math.round(a * 255) << 24) | rgb;
    }

    public void setColor(int argb) {
        float[] hsb = dev.skui.core.theme.Colors.rgbToHsb(argb);
        if (hsb[1] > 0 && hsb[2] > 0) h = hsb[0];
        s = hsb[1];
        v = hsb[2];
        a = (argb >>> 24) / 255f;
        changed();
    }

    public void onChange(Consumer<Integer> l) { listeners.add(l); }

    private void changed() {
        syncHex();
        repaint();
        int c = getColor();
        for (Consumer<Integer> l : List.copyOf(listeners)) l.accept(c);
    }

    private void syncHex() {
        if (hex == null) return;
        int c = getColor();
        String t = a >= 0.999f ? String.format(Locale.ROOT, "#%06X", c & 0xFFFFFF) : String.format(Locale.ROOT, "#%08X", c);
        if (!hex.isFocusOwner()) hex.setText(t);
    }

    private void parseHex() {
        String t = hex.getText().trim().replace("#", "");
        try {
            long val = Long.parseLong(t, 16);
            if (t.length() == 6) setColor((int) (0xFF000000L | val));
            else if (t.length() == 8) setColor((int) val);
            else if (t.length() == 3) {
                int r = (int) (val >> 8 & 15) * 17, g = (int) (val >> 4 & 15) * 17, b = (int) (val & 15) * 17;
                setColor(0xFF000000 | r << 16 | g << 8 | b);
            }
        } catch (NumberFormatException ignored) {}
        hex.setText(String.format(Locale.ROOT, "#%06X", getColor() & 0xFFFFFF));
    }

    /** Opens a modal colour dialog; the callback gets the colour, or null if cancelled. */
    public static void showDialog(Window owner, String title, int initial, Consumer<Integer> result) {
        Integer[] r = {null};
        Dialog d = new Dialog(owner, title, true);
        d.setResizable(false);
        ColorChooser cc = new ColorChooser(initial);
        Button ok = Button.primary("OK", null), cancel = new Button("Cancel", d::close);
        ok.onAction(() -> { r[0] = cc.getColor(); d.close(); });
        Panel root = new Panel(new BorderLayout(12, 12));
        root.setPadding(Insets.of(14));
        root.add(cc, BorderLayout.CENTER);
        root.add(Panel.row(8, Spacer.glue(), cancel, ok), BorderLayout.SOUTH);
        d.setContent(root);
        d.pack();
        d.addCloseListener(() -> result.accept(r[0]));
        d.show();
    }

    static void checkerboard(Graphics g, float x, float y, float w, float h) {
        g.color(0xFFFFFFFF).fillRect(x, y, w, h);
        g.color(0xFFCCCCCC);
        for (float yy = 0; yy < h; yy += 6) for (float xx = ((int) (yy / 6) % 2) * 6; xx < w; xx += 12) g.fillRect(x + xx, y + yy, Math.min(6, w - xx), Math.min(6, h - yy));
    }

    private final class SVSquare extends Component {
        @Override protected Size computePreferredSize() { return new Size(180, 160); }

        @Override protected void onMouse(MouseEvent e) {
            if (e.type() == MouseEvent.Type.PRESSED || e.type() == MouseEvent.Type.DRAGGED) {
                s = Math.max(0, Math.min(1, e.x() / getWidth()));
                v = 1 - Math.max(0, Math.min(1, e.y() / getHeight()));
                changed();
            }
        }

        @Override protected void paint(Graphics g) {
            float w = getWidth(), ht = getHeight();
            int save = g.save();
            g.clipRoundRect(0, 0, w, ht, Metrics.RADIUS);
            int hue = dev.skui.core.theme.Colors.hsbToRgb(h, 1, 1) | 0xFF000000;
            try (Shader sat = Shader.makeLinearGradient(0, 0, w, 0, new int[]{0xFFFFFFFF, hue});
                 Shader val = Shader.makeLinearGradient(0, 0, 0, ht, new int[]{0x00000000, 0xFF000000});
                 Paint p = new Paint()) {
                g.canvas().drawRect(Rect.makeWH(w, ht), p.setShader(sat));
                g.canvas().drawRect(Rect.makeWH(w, ht), p.setShader(val));
            }
            g.restore(save);
            float cx = s * w, cy = (1 - v) * ht;
            g.color(0xFFFFFFFF).strokeWidth(2).drawCircle(cx, cy, 6);
            g.color(0x80000000).strokeWidth(1).drawCircle(cx, cy, 7.5f);
        }
    }

    /** Vertical hue (or alpha) strip. */
    private final class Strip extends Component {
        private final boolean hue;

        Strip(boolean hue) { this.hue = hue; }

        @Override protected Size computePreferredSize() { return new Size(16, 160); }

        @Override protected void onMouse(MouseEvent e) {
            if (e.type() == MouseEvent.Type.PRESSED || e.type() == MouseEvent.Type.DRAGGED) {
                float t = Math.max(0, Math.min(1, e.y() / getHeight()));
                if (hue) h = Math.min(0.9999f, t); else a = 1 - t;
                changed();
            }
        }

        @Override protected void paint(Graphics g) {
            float w = getWidth(), ht = getHeight();
            int save = g.save();
            g.clipRoundRect(0, 0, w, ht, w / 2);
            try (Paint p = new Paint()) {
                Shader sh;
                if (hue) {
                    int[] cs = new int[7];
                    for (int i = 0; i < 7; i++) cs[i] = dev.skui.core.theme.Colors.hsbToRgb(i / 6f, 1, 1) | 0xFF000000;
                    sh = Shader.makeLinearGradient(0, 0, 0, ht, cs);
                } else {
                    checkerboard(g, 0, 0, w, ht);
                    int c = getColor() | 0xFF000000;
                    sh = Shader.makeLinearGradient(0, 0, 0, ht, new int[]{c, c & 0xFFFFFF});
                }
                g.canvas().drawRect(Rect.makeWH(w, ht), p.setShader(sh));
                sh.close();
            }
            g.restore(save);
            float y = (hue ? h : 1 - a) * ht;
            g.color(0xFFFFFFFF).strokeWidth(2).drawRoundRect(1, Math.max(1, Math.min(ht - 7, y - 3)), w - 2, 6, 3);
            g.color(0x80000000).strokeWidth(1).drawRoundRect(0, Math.max(0, Math.min(ht - 8, y - 4)), w, 8, 4);
        }
    }

    private final class Preview extends Component {
        @Override protected Size computePreferredSize() { return new Size(90, 48); }

        @Override protected void paint(Graphics g) {
            int save = g.save();
            g.clipRoundRect(0, 0, getWidth(), getHeight(), Metrics.RADIUS);
            checkerboard(g, 0, 0, getWidth(), getHeight());
            g.color(getColor()).fillRect(0, 0, getWidth(), getHeight());
            g.restore(save);
            g.color(theme().controlBorder()).strokeWidth(1).drawRoundRect(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, Metrics.RADIUS);
        }
    }

    private final class Swatch extends Component {
        private final int color;

        Swatch(int c) { color = c; setTooltip(String.format(Locale.ROOT, "#%08X", c)); }

        @Override protected Size computePreferredSize() { return new Size(22, 22); }

        @Override protected void onMouse(MouseEvent e) {
            if (e.type() == MouseEvent.Type.CLICKED) setColor(color);
            else if (e.type() == MouseEvent.Type.ENTERED || e.type() == MouseEvent.Type.EXITED) repaint();
        }

        @Override protected void paint(Graphics g) {
            int save = g.save();
            g.clipRoundRect(0, 0, getWidth(), getHeight(), 4);
            checkerboard(g, 0, 0, getWidth(), getHeight());
            g.color(color).fillRect(0, 0, getWidth(), getHeight());
            g.restore(save);
            g.color(isHovered() ? theme().accent() : theme().controlBorder()).strokeWidth(isHovered() ? 2 : 1).drawRoundRect(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, 4);
        }
    }
}
