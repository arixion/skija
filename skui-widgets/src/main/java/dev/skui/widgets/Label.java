package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.theme.Metrics;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Font;

/** Static text (optionally multi-line with '\n', or word-wrapped) with an optional leading icon. */
public class Label extends Component {
    public enum Align { LEADING, CENTER, TRAILING }

    private String text;
    private Icon icon;
    private Align align = Align.LEADING;
    private boolean wrap, secondary;
    private float lineSpacing = 1;
    private Integer color;

    public Label() { this(""); }

    public Label(String text) { this.text = text == null ? "" : text; }

    public Label(String text, Icon icon) { this(text); this.icon = icon; }

    public String getText() { return text; }
    public void setText(String t) { text = t == null ? "" : t; revalidate(); repaint(); }

    public Icon getIcon() { return icon; }
    public void setIcon(Icon i) { icon = i; revalidate(); }

    public Label align(Align a) { align = a; repaint(); return this; }

    /** Word-wraps to the label's width (its preferred width is then a hint). */
    public Label wrap(boolean w) { wrap = w; revalidate(); return this; }

    /** Dimmed text for hints and captions. */
    public Label secondary() { secondary = true; repaint(); return this; }

    public Label color(int argb) { color = argb; repaint(); return this; }

    public Label font(Font f) { setFont(f); return this; }

    /** Big bold heading. */
    public static Label heading(String text) { return new Label(text).font(Style.heading(18)); }

    public static Label title(String text) { return new Label(text).font(Style.bold()); }

    private float lineHeight() { return (float) Math.ceil(font().getSpacing() * lineSpacing); }

    /** Line height as a multiple of the font's (1 = the font's own spacing). */
    public Label lineSpacing(float multiple) { lineSpacing = multiple; revalidate(); return this; }

    private String cacheText;
    private float cacheW = -1;
    private Font cacheFont;
    private String[] cacheLines;

    private String[] lines(float maxW) {
        if (!wrap || maxW <= 0) return text.split("\n", -1);
        Font f0 = font();
        if (text.equals(cacheText) && maxW == cacheW && f0 == cacheFont) return cacheLines;
        cacheLines = breakLines(maxW);
        cacheText = text;
        cacheW = maxW;
        cacheFont = f0;
        return cacheLines;
    }

    private String[] breakLines(float maxW) {
        java.util.List<String> out = new java.util.ArrayList<>();
        Font f = font();
        for (String para : text.split("\n", -1)) {
            String[] words = para.split(" ", -1);
            StringBuilder line = new StringBuilder();
            boolean first = true;
            for (String w : words) {
                String cand = first ? w : line + " " + w;
                if (!first && !line.toString().isBlank() && f.measureTextWidth(cand) > maxW) {
                    out.add(line.toString());
                    line = new StringBuilder(w);
                } else line = new StringBuilder(cand);
                first = false;
            }
            out.add(line.toString());
        }
        return out.toArray(String[]::new);
    }

    private float iconSpace() { return icon == null ? 0 : icon.width() + (text.isEmpty() ? 0 : 6); }

    @Override
    protected Size computePreferredSize() {
        Font f = font();
        float w = 0;
        for (String l : text.split("\n", -1)) w = Math.max(w, Style.textWidth(f, l));
        w = (float) Math.ceil(w + iconSpace()) + getPadding().horizontal();
        if (wrap) w = Math.min(w, 560);
        return new Size(w, computeHeightForWidth(w));
    }

    @Override
    protected float computeHeightForWidth(float width) {
        String[] ls = lines(Math.max(1, width - getPadding().horizontal() - iconSpace()));
        float h = Math.max(ls.length * lineHeight(), icon != null ? icon.height() : 0);
        return Math.max(h, wrap ? lineHeight() : Metrics.CONTROL_HEIGHT - 8) + getPadding().vertical();
    }

    @Override
    protected Size computeMinimumSize() { return wrap ? new Size(40, lineHeight()) : getPreferredSize(); }

    @Override
    protected void paint(Graphics g) {
        Font f = font();
        Insets pad = getPadding();
        float iw = iconSpace();
        float avail = getWidth() - pad.horizontal() - iw;
        String[] ls = lines(avail);
        float lh = lineHeight();
        float total = ls.length * lh;
        float y = pad.top() + (getHeight() - pad.vertical() - total) / 2;
        int c = !isEnabledInHierarchy() ? theme().disabledText() : color != null ? color : secondary ? theme().secondaryText() : theme().text();
        float widest = 0;
        for (String l : ls) widest = Math.max(widest, Style.textWidth(f, l));
        float x0 = switch (align) {
            case LEADING -> pad.left();
            case CENTER -> pad.left() + (getWidth() - pad.horizontal() - widest - iw) / 2;
            case TRAILING -> getWidth() - pad.right() - widest - iw;
        };
        if (icon != null) icon.paint(g, x0, pad.top() + (getHeight() - pad.vertical() - icon.height()) / 2, c); // centred with the text, inside the padding
        for (String l : ls) {
            float lx = x0 + iw;
            if (align == Align.CENTER) lx = pad.left() + iw + (getWidth() - pad.horizontal() - iw - Style.textWidth(f, l)) / 2;
            else if (align == Align.TRAILING) lx = getWidth() - pad.right() - Style.textWidth(f, l);
            Style.textClipped(g, f, c, l, lx, y, lh, Math.max(0, getWidth() - lx - pad.right()));
            y += lh;
        }
    }
}
