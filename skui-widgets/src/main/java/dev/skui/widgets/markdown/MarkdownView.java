package dev.skui.widgets.markdown;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Colors;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.CursorShape;
import dev.skui.render.Fonts;
import dev.skui.render.Graphics;
import dev.skui.widgets.markdown.Markdown.*;
import dev.skui.widgets.selection.Selectable;
import io.github.humbleui.skija.FontStyle;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.paragraph.DecorationLineStyle;
import io.github.humbleui.skija.paragraph.DecorationStyle;
import io.github.humbleui.skija.paragraph.ParagraphBuilder;
import io.github.humbleui.skija.paragraph.ParagraphStyle;
import io.github.humbleui.skija.paragraph.RectHeightMode;
import io.github.humbleui.skija.paragraph.RectWidthMode;
import io.github.humbleui.skija.paragraph.TextBox;
import io.github.humbleui.skija.paragraph.TextStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Shows Markdown (see {@link Markdown} for what is understood) as formatted text that wraps to the view's width.
 * {@link #setMarkdown} can be called again as text streams in: blocks that didn't change are kept. Links call
 * {@link #onLink}. {@link #setPlainText} shows text as it is instead. Each paragraph is {@link Selectable}: inside a
 * {@link dev.skui.widgets.selection.SelectionArea} its text can be selected and copied. UI thread only.
 */
public class MarkdownView extends Container {
    private static final float GAP = 12, ITEM_GAP = 4;
    private String source = "";
    private List<Block> blocks = List.of();
    private float lineSpacing = 1.4f;
    private Consumer<String> onLink = u -> {};
    private boolean plain, secondary;

    public MarkdownView() {}

    public MarkdownView(String markdown) { setMarkdown(markdown); }

    public String getMarkdown() { return source; }

    /** Line height as a multiple of the font's (default 1.4). */
    public MarkdownView lineSpacing(float multiple) { lineSpacing = multiple; rebuildAll(); return this; }

    /** Draws all the text in the secondary (dimmed) colour. */
    public MarkdownView secondary(boolean dim) {
        if (dim != secondary) { secondary = dim; rebuildAll(); }
        return this;
    }

    private void rebuildAll() { List<Block> b = blocks; rebuild(List.of()); rebuild(b); }

    /** Shows {@code text} as it is (one paragraph, line breaks kept), with no Markdown formatting. */
    public void setPlainText(String text) {
        plain = true;
        source = text == null ? "" : text;
        List<Block> one = List.of(new Paragraph(List.of(new Span(source, 0, null))));
        if (!one.equals(blocks)) rebuild(one);
    }

    /** Called with a link's target when it is clicked. */
    public MarkdownView onLink(Consumer<String> c) { onLink = c; return this; }

    public void setMarkdown(String markdown) {
        plain = false;
        source = markdown == null ? "" : markdown;
        List<Block> parsed = Markdown.parse(source);
        if (parsed.equals(blocks)) return;
        rebuild(parsed);
    }

    /** The parsed blocks shown (for tests). */
    public List<Block> blocks() { return blocks; }

    private void rebuild(List<Block> next) {
        // keep the views of leading blocks that are unchanged (streaming only ever changes the end)
        List<Component> old = getComponents();
        int keep = 0;
        while (keep < next.size() && keep < blocks.size() && keep < old.size() && next.get(keep).equals(blocks.get(keep))) keep++;
        for (int i = old.size() - 1; i >= keep; i--) remove(old.get(i));
        for (int i = keep; i < next.size(); i++) add(view(next.get(i), 0));
        blocks = List.copyOf(next);
        revalidate();
        repaint();
    }

    // ---- block views ------------------------------------------------------------------------------

    /** {@code quoteDepth} > 0 dims the text. */
    private Component view(Block b, int quoteDepth) {
        return switch (b) {
            case Heading h -> new Text(h.text(), switch (h.level()) { case 1 -> 22f; case 2 -> 19f; case 3 -> 16.5f; default -> 15f; }, true, quoteDepth > 0 || secondary, false);
            case Paragraph p -> new Text(p.text(), Fonts.DEFAULT_SIZE, false, quoteDepth > 0 || secondary, false);
            case Code c -> new CodeBlock(c.text(), c.language());
            case Quote q -> new QuoteBlock(column(q.blocks(), quoteDepth + 1, GAP));
            case ListBlock l -> new ListView(l, quoteDepth);
            case Rule r -> new RuleView();
            case Table t -> new TableView(t, quoteDepth > 0);
        };
    }

    private Column column(List<Block> bs, int quoteDepth, float gap) {
        Column c = new Column(gap);
        for (Block b : bs) c.add(view(b, quoteDepth));
        return c;
    }

    @Override
    public void doLayout() { Column.stack(this, getComponents(), getWidth(), GAP); }

    @Override
    protected float computeHeightForWidth(float width) { return Column.height(getComponents(), width, GAP); }

    @Override
    protected Size computePreferredSize() { return Column.preferred(getComponents(), GAP); }

    /** Children stacked top to bottom at full width. */
    static final class Column extends Container {
        private final float gap;

        Column(float gap) { this.gap = gap; }

        static void stack(Container c, List<Component> cs, float w, float gap) {
            float y = 0;
            for (Component k : cs) {
                float h = k.heightForWidth(w);
                k.setBounds(0, y, w, h);
                y += h + gap;
            }
        }

        static float height(List<Component> cs, float w, float gap) {
            float h = 0;
            for (Component k : cs) h += k.heightForWidth(w) + gap;
            return cs.isEmpty() ? 0 : h - gap;
        }

        static Size preferred(List<Component> cs, float gap) {
            float w = 0;
            for (Component k : cs) w = Math.max(w, k.getPreferredSize().width());
            return new Size(w, height(cs, w, gap));
        }

        @Override public void doLayout() { stack(this, getComponents(), getWidth(), gap); }

        @Override protected float computeHeightForWidth(float width) { return height(getComponents(), width, gap); }

        @Override protected Size computePreferredSize() { return preferred(getComponents(), gap); }
    }

    /**
     * A wrapped paragraph of styled spans, laid out by Skia's paragraph engine. Selectable. In code (mono), box
     * and block characters are drawn as shapes ({@link BoxDrawing}) over invisible glyphs.
     */
    final class Text extends Component implements Selectable {
        private final List<Span> spans;
        private final float size;
        private final boolean bold, dim, mono;
        private io.github.humbleui.skija.paragraph.Paragraph para;
        private Theme builtFor;
        private float laidOutAt = -1;
        private final List<int[]> links = new ArrayList<>(); // [start, end, span index]
        private final String text;
        private int selStart, selEnd;
        private boolean selActive;
        private float pressX = Float.NaN, pressY;
        /** Syntax colours for code (offsets into {@link #text}); empty for plain text. */
        List<dev.skui.widgets.code.Syntax.Token> tokens = List.of();
        /** Box/block characters to draw: [offset, x, y, w, h] per cell, for the current layout. */
        private float[][] boxCells;

        Text(List<Span> spans, float size, boolean bold, boolean dim, boolean mono) {
            this.spans = spans;
            this.size = size;
            this.bold = bold;
            this.dim = dim;
            this.mono = mono;
            this.text = Markdown.plain(spans);
            setCursor(CursorShape.TEXT);
        }

        private io.github.humbleui.skija.paragraph.Paragraph paragraph(float width) {
            Theme t = theme();
            if (para == null || builtFor != t) {
                if (para != null) para.close();
                para = build(t);
                builtFor = t;
                laidOutAt = -1;
            }
            float w = Math.max(1, width);
            if (w != laidOutAt) { para.layout(w); laidOutAt = w; boxCells = null; }
            return para;
        }

        /** The text font, then one-colour emoji fonts: emoji take the text colour, like the icons around them. */
        private static String[] families(String main) {
            String[] emoji = Fonts.monochromeEmojiFamilies();
            String[] f = new String[1 + emoji.length];
            f[0] = main;
            System.arraycopy(emoji, 0, f, 1, emoji.length);
            return f;
        }

        /** Adds code text with its box/block characters invisible (they are drawn as shapes instead). */
        private static void addWithBoxes(ParagraphBuilder pb, TextStyle ts, String s) {
            int color = ts.getColor();
            int i = 0;
            while (i < s.length()) {
                boolean box = BoxDrawing.handles(s.charAt(i));
                int j = i;
                while (j < s.length() && BoxDrawing.handles(s.charAt(j)) == box) j++;
                ts.setColor(box ? 0 : color);
                pb.pushStyle(ts).addText(s.substring(i, j)).popStyle();
                i = j;
            }
            ts.setColor(color);
        }

        /** Adds code coloured by its syntax tokens (comments in italics); the rest keeps the text colour. */
        private void addHighlighted(ParagraphBuilder pb, TextStyle ts, String s, int offset, Theme t) {
            int color = ts.getColor(), at = 0;
            FontStyle plain = ts.getFontStyle();
            for (var tok : tokens) {
                int a = Math.max(0, tok.start() - offset), b = Math.min(s.length(), tok.end() - offset);
                if (b <= a || a < at) continue;
                if (a > at) addPiece(pb, ts, s.substring(at, a));
                ts.setColor(dev.skui.widgets.code.Syntax.color(tok.kind(), t));
                if (dev.skui.widgets.code.Syntax.italic(tok.kind())) ts.setFontStyle(FontStyle.ITALIC);
                addPiece(pb, ts, s.substring(a, b));
                ts.setColor(color);
                ts.setFontStyle(plain);
                at = b;
            }
            if (at < s.length()) addPiece(pb, ts, s.substring(at));
        }

        private static void addPiece(ParagraphBuilder pb, TextStyle ts, String s) {
            if (drawsBoxes(s)) addWithBoxes(pb, ts, s);
            else pb.pushStyle(ts).addText(s).popStyle();
        }

        /** Code: the code font, other monospace fonts for what it lacks (so columns stay aligned), then emoji. */
        private static String[] codeFamilies(String main) {
            List<String> f = new ArrayList<>(List.of(main, "DejaVu Sans Mono", "Noto Sans Mono", "Liberation Mono"));
            f.addAll(List.of(Fonts.monochromeEmojiFamilies()));
            return f.stream().distinct().toArray(String[]::new);
        }

        /** True if the text has box-drawing or block characters (diagrams, tables drawn in text). */
        static boolean drawsBoxes(String s) {
            return s.chars().anyMatch(c -> c >= 0x2500 && c <= 0x259F);
        }

        private io.github.humbleui.skija.paragraph.Paragraph build(Theme t) {
            String ui = Fonts.uiTypeface().getFamilyName(), code = Fonts.mono(13).getTypeface().getFamilyName();
            int fg = dim ? t.secondaryText() : t.text();
            links.clear();
            try (ParagraphStyle ps = new ParagraphStyle();
                 ParagraphBuilder pb = new ParagraphBuilder(ps, Fonts.collection())) {
                int pos = 0;
                for (int i = 0; i < spans.size(); i++) {
                    Span sp = spans.get(i);
                    boolean isCode = mono || sp.is(Span.CODE);
                    try (TextStyle ts = new TextStyle()) {
                        ts.setFontFamilies(isCode ? codeFamilies(code) : families(ui))
                                .setFontSize(isCode && !mono ? size * 0.9f : mono ? 13f : size);
                        // box-drawing lines only join at the font's own line height
                        if (!(mono && drawsBoxes(sp.text()))) ts.setHeight(mono ? 1.55f : lineSpacing);
                        ts
                                .setColor(sp.url() != null ? t.link() : fg)
                                .setFontStyle(fontStyle(bold || sp.is(Span.BOLD), sp.is(Span.ITALIC)));
                        if (sp.is(Span.STRIKE) || sp.url() != null) {
                            ts.setDecorationStyle(new DecorationStyle(sp.url() != null, false, sp.is(Span.STRIKE), true,
                                    sp.url() != null ? Colors.withAlpha(t.link(), 0x80) : fg, DecorationLineStyle.SOLID, 1f));
                        }
                        if (mono && !tokens.isEmpty()) {
                            addHighlighted(pb, ts, sp.text(), pos, t);
                        } else if (mono && drawsBoxes(sp.text())) {
                            addWithBoxes(pb, ts, sp.text());
                        } else if (sp.is(Span.CODE) && !mono) {
                            try (Paint bg = new Paint().setColor(Colors.mix(t.text(), t.windowBackground(), 0.9f))) {
                                ts.setBackground(bg);
                                pb.pushStyle(ts).addText(sp.text()).popStyle();
                            }
                        } else {
                            pb.pushStyle(ts).addText(sp.text()).popStyle();
                        }
                    }
                    if (sp.url() != null) links.add(new int[]{pos, pos + sp.text().length(), i});
                    pos += sp.text().length();
                }
                if (spans.isEmpty()) {
                    try (TextStyle ts = new TextStyle().setFontFamilies(new String[]{ui}).setFontSize(size).setHeight(lineSpacing)) {
                        pb.pushStyle(ts).addText("").popStyle();
                    }
                }
                return pb.build();
            }
        }

        private static FontStyle fontStyle(boolean bold, boolean italic) {
            return bold && italic ? FontStyle.BOLD_ITALIC : bold ? FontStyle.BOLD : italic ? FontStyle.ITALIC : FontStyle.NORMAL;
        }

        @Override
        protected float computeHeightForWidth(float width) { return (float) Math.ceil(paragraph(width).getHeight()); }

        @Override
        protected Size computePreferredSize() {
            float w = (float) Math.ceil(paragraph(100_000).getMaxIntrinsicWidth()) + 1;
            return new Size(w, computeHeightForWidth(w));
        }

        @Override
        protected void paint(Graphics g) {
            Theme t = theme();
            var p = paragraph(getWidth());
            if (selStart < selEnd) {
                g.color(selActive ? t.textSelection() : t.selectionInactive());
                for (TextBox box : p.getRectsForRange(selStart, selEnd, RectHeightMode.MAX, RectWidthMode.TIGHT)) {
                    var r = box.getRect();
                    g.fillRect(r.getLeft(), r.getTop(), r.getWidth(), r.getHeight());
                }
            }
            p.paint(g.canvas(), 0, 0);
            if (mono) {
                int fg = dim ? t.secondaryText() : t.text();
                for (float[] cell : boxCells(p)) {
                    BoxDrawing.paint(g.canvas(), text.charAt((int) cell[0]), cell[1], cell[2], cell[3], cell[4], fg);
                }
            }
        }

        private float[][] boxCells(io.github.humbleui.skija.paragraph.Paragraph p) {
            if (boxCells != null) return boxCells;
            List<float[]> cells = new ArrayList<>();
            for (int i = 0; i < text.length(); i++) {
                if (!BoxDrawing.handles(text.charAt(i))) continue;
                TextBox[] r = p.getRectsForRange(i, i + 1, RectHeightMode.MAX, RectWidthMode.TIGHT);
                if (r.length == 0) continue;
                var b = r[0].getRect();
                cells.add(new float[]{i, b.getLeft(), b.getTop(), b.getWidth(), b.getHeight()});
            }
            return boxCells = cells.toArray(float[][]::new);
        }

        // ---- Selectable ---------------------------------------------------------------------------

        @Override public String selectableText() { return text; }

        @Override
        public int offsetAt(float x, float y) {
            int pos = paragraph(getWidth()).getGlyphPositionAtCoordinate(x, y).getPosition();
            return Math.clamp(pos, 0, text.length());
        }

        @Override
        public int[] wordAt(int offset) {
            if (text.isEmpty()) return new int[]{0, 0};
            var r = paragraph(getWidth()).getWordBoundary(Math.min(offset, text.length() - 1));
            return new int[]{Math.clamp(r.getStart(), 0, text.length()), Math.clamp(r.getEnd(), 0, text.length())};
        }

        private io.github.humbleui.skija.paragraph.LineMetrics[] lines() { return paragraph(getWidth()).getLineMetrics(); }

        private int lineIndex(io.github.humbleui.skija.paragraph.LineMetrics[] ls, int offset) {
            for (int i = 0; i < ls.length; i++) if (offset < ls[i].getEndIndex() || i == ls.length - 1) return i;
            return 0;
        }

        @Override
        public int[] lineAt(int offset) {
            var ls = lines();
            if (ls.length == 0) return new int[]{0, text.length()};
            var l = ls[lineIndex(ls, offset)];
            return new int[]{(int) l.getStartIndex(), (int) Math.min(text.length(), l.getEndExcludingWhitespaces())};
        }

        @Override
        public int verticalMove(int offset, int dir, float x) {
            var ls = lines();
            int i = lineIndex(ls, offset) + dir;
            if (i < 0 || i >= ls.length) return -1;
            var l = ls[i];
            return offsetAt(x, (float) (l.getBaseline() - l.getAscent() / 2));
        }

        @Override
        public float caretX(int offset) {
            var p = paragraph(getWidth());
            if (offset < text.length()) {
                TextBox[] r = p.getRectsForRange(offset, offset + 1, RectHeightMode.MAX, RectWidthMode.TIGHT);
                if (r.length > 0) return r[0].getRect().getLeft();
            }
            if (offset > 0) {
                TextBox[] r = p.getRectsForRange(offset - 1, offset, RectHeightMode.MAX, RectWidthMode.TIGHT);
                if (r.length > 0) return r[0].getRect().getRight();
            }
            return 0;
        }

        @Override
        public void setSelectionHighlight(int start, int end, boolean active) {
            if (start == selStart && end == selEnd && active == selActive) return;
            selStart = start;
            selEnd = end;
            selActive = active;
            repaint();
        }

        /** The highlighted range (for tests). */
        int[] highlight() { return new int[]{selStart, selEnd}; }

        /** The link under (x, y), or null. */
        private String linkAt(float x, float y) {
            if (links.isEmpty()) return null;
            var p = paragraph(getWidth());
            for (int[] l : links) {
                for (TextBox box : p.getRectsForRange(l[0], l[1], RectHeightMode.MAX, RectWidthMode.TIGHT)) {
                    var r = box.getRect();
                    if (x >= r.getLeft() && x <= r.getRight() && y >= r.getTop() && y <= r.getBottom()) return spans.get(l[2]).url();
                }
            }
            return null;
        }

        @Override
        protected void onMouse(MouseEvent e) {
            switch (e.type()) {
                case MOVED, ENTERED -> {
                    CursorShape want = linkAt(e.x(), e.y()) != null ? CursorShape.POINTER : CursorShape.TEXT;
                    if (!Objects.equals(want, getCursor())) setCursor(want);
                }
                case PRESSED -> { pressX = e.x(); pressY = e.y(); }
                case CLICKED -> {
                    // a click, not the end of a drag that selected text
                    boolean still = !Float.isNaN(pressX) && Math.abs(e.x() - pressX) < 4 && Math.abs(e.y() - pressY) < 4;
                    String u = e.isLeft() && still && e.clickCount() == 1 ? linkAt(e.x(), e.y()) : null;
                    if (u != null) { onLink.accept(u); e.consume(); }
                }
                default -> {}
            }
        }

        String plain() { return Markdown.plain(spans); }
    }

    /**
     * A fenced code block. Lines never wrap (diagrams and aligned columns stay intact); a block wider than the
     * column scrolls sideways with a horizontal wheel or Shift+wheel, and shows a thin bar while it does.
     */
    final class CodeBlock extends Container {
        private static final float PAD_X = 12, PAD_Y = 10, BAR = 3;
        private final Text text;
        private final Container viewport = new Container() {};
        private float scrollX;

        CodeBlock(String code, String language) {
            text = new Text(List.of(new Span(code, 0, null)), 13, false, false, true);
            text.tokens = dev.skui.widgets.code.Syntax.highlight(code, language);
            viewport.add(text);
            add(viewport);
        }

        private float contentWidth() { return text.getPreferredSize().width(); }

        private float maxScroll() { return Math.max(0, contentWidth() - (getWidth() - 2 * PAD_X)); }

        @Override public void doLayout() {
            scrollX = Math.min(scrollX, maxScroll());
            viewport.setBounds(PAD_X, PAD_Y, Math.max(0, getWidth() - 2 * PAD_X), getHeight() - 2 * PAD_Y);
            Size s = text.getPreferredSize();
            text.setBounds(-scrollX, 0, Math.max(s.width(), viewport.getWidth()), s.height());
        }

        @Override protected float computeHeightForWidth(float width) { return text.getPreferredSize().height() + 2 * PAD_Y; }

        @Override protected Size computePreferredSize() {
            Size s = text.getPreferredSize();
            return new Size(s.width() + 2 * PAD_X, s.height() + 2 * PAD_Y);
        }

        @Override
        protected void onScroll(dev.skui.core.event.ScrollEvent e) {
            float dx = e.dx() != 0 ? e.dx() : e.isShift() ? e.dy() : 0;
            float max = maxScroll();
            if (dx == 0 || max == 0) return; // vertical scrolling goes on to the page
            float before = scrollX;
            scrollX = Math.clamp(scrollX + dx * 2.5f, 0, max);
            if (scrollX != before) { doLayout(); repaint(); }
            e.consume();
        }

        void dispatchScrollForTest(dev.skui.core.event.ScrollEvent e) { onScroll(e); }

        /** How far it is scrolled sideways (for tests). */
        float scrollX() { return scrollX; }

        @Override
        protected void paint(Graphics g) {
            Theme t = theme();
            g.color(Colors.mix(t.text(), t.windowBackground(), 0.93f)).fillRoundRect(0, 0, getWidth(), getHeight(), Metrics.RADIUS);
            float max = maxScroll();
            if (max > 0) { // a thin bar along the bottom: where the visible part is in the whole width
                float track = getWidth() - 2 * PAD_X, thumb = Math.max(24, track * track / contentWidth());
                float x = PAD_X + (track - thumb) * (scrollX / max);
                g.color(Colors.withAlpha(t.secondaryText(), 0x60)).fillRoundRect(x, getHeight() - BAR - 3, thumb, BAR, BAR / 2);
            }
        }
    }

    /** A block quote: a bar on the left, dimmed content. */
    static final class QuoteBlock extends Container {
        private static final float INDENT = 14;
        private final Column body;

        QuoteBlock(Column body) {
            this.body = body;
            add(body);
        }

        @Override public void doLayout() { body.setBounds(INDENT, 0, getWidth() - INDENT, getHeight()); }

        @Override protected float computeHeightForWidth(float width) { return body.heightForWidth(width - INDENT); }

        @Override protected Size computePreferredSize() { Size s = body.getPreferredSize(); return new Size(s.width() + INDENT, s.height()); }

        @Override
        protected void paint(Graphics g) { g.color(theme().separator()).fillRoundRect(0, 0, 3, getHeight(), 1.5f); }
    }

    /** A bullet or numbered list; each item's blocks are indented after its marker. */
    final class ListView extends Container {
        private final ListBlock list;
        private final List<Column> items = new ArrayList<>();
        private final float indent;

        ListView(ListBlock list, int quoteDepth) {
            this.list = list;
            for (List<Block> item : list.items()) {
                Column c = column(item, quoteDepth, 8);
                items.add(c);
                add(c);
            }
            int last = list.start() + list.items().size() - 1;
            indent = list.ordered() ? Math.max(22, Fonts.defaultFont().measureTextWidth(last + ".") + 10) : 20;
        }

        @Override
        public void doLayout() {
            float y = 0;
            for (Column c : items) {
                float h = c.heightForWidth(getWidth() - indent);
                c.setBounds(indent, y, getWidth() - indent, h);
                y += h + ITEM_GAP;
            }
        }

        @Override
        protected float computeHeightForWidth(float width) {
            float h = 0;
            for (Column c : items) h += c.heightForWidth(width - indent) + ITEM_GAP;
            return items.isEmpty() ? 0 : h - ITEM_GAP;
        }

        @Override
        protected Size computePreferredSize() {
            float w = 0;
            for (Column c : items) w = Math.max(w, c.getPreferredSize().width());
            return new Size(w + indent, computeHeightForWidth(w + indent));
        }

        @Override
        protected void paint(Graphics g) {
            Theme t = theme();
            var f = Fonts.defaultFont();
            // the marker sits on the item's first line: centre it on that line's height
            float line = (float) Math.ceil(f.getSpacing() * lineSpacing);
            for (int i = 0; i < items.size(); i++) {
                Column c = items.get(i);
                float cy = c.getY() + line / 2;
                if (list.ordered()) {
                    String m = (list.start() + i) + ".";
                    g.font(f).color(t.secondaryText());
                    g.drawString(m, indent - 6 - f.measureTextWidth(m), g.centeredBaseline(cy - line / 2, line));
                } else {
                    g.color(t.secondaryText()).fillCircle(indent - 12, cy, 2.5f);
                }
            }
        }
    }

    static final class RuleView extends Component {
        @Override protected Size computePreferredSize() { return new Size(40, 9); }

        @Override protected void paint(Graphics g) { g.color(theme().separator()).fillRect(0, 4, getWidth(), 1); }
    }

    /** A table: column widths follow the content, shrinking to fit; the header row is bold. */
    final class TableView extends Container {
        private static final float PAD_X = 10, PAD_Y = 6;
        private final Table table;
        private final List<List<Text>> rows = new ArrayList<>();
        private float[] cols = new float[0];
        private float laidW = -1;

        TableView(Table table, boolean dim) {
            this.table = table;
            List<List<List<Span>>> all = new ArrayList<>();
            all.add(table.header());
            all.addAll(table.rows());
            for (int r = 0; r < all.size(); r++) {
                List<Text> row = new ArrayList<>();
                for (List<Span> cell : all.get(r)) {
                    Text t = new Text(cell, Fonts.DEFAULT_SIZE, r == 0, dim, false);
                    row.add(t);
                    add(t);
                }
                rows.add(row);
            }
        }

        private float[] columns(float width) {
            if (width == laidW) return cols;
            int n = table.header().size();
            float[] natural = new float[n], min = new float[n];
            for (List<Text> row : rows) {
                for (int c = 0; c < n; c++) {
                    natural[c] = Math.max(natural[c], row.get(c).getPreferredSize().width() + 2 * PAD_X);
                    min[c] = Math.max(min[c], Math.min(natural[c], 80));
                }
            }
            float total = 0;
            for (float v : natural) total += v;
            float[] w = natural.clone();
            if (total > width && total > 0) {
                // shrink the columns that are wider than their minimum, in proportion
                float extra = total - width, shrinkable = 0;
                for (int c = 0; c < n; c++) shrinkable += natural[c] - min[c];
                for (int c = 0; c < n; c++) w[c] = shrinkable > 0 ? natural[c] - extra * (natural[c] - min[c]) / shrinkable : width / n;
                for (int c = 0; c < n; c++) w[c] = Math.max(w[c], Math.min(min[c], width / n));
            }
            cols = w;
            laidW = width;
            return w;
        }

        private float rowHeight(List<Text> row, float[] w) {
            float h = 0;
            for (int c = 0; c < row.size(); c++) h = Math.max(h, row.get(c).heightForWidth(w[c] - 2 * PAD_X));
            return h + 2 * PAD_Y;
        }

        @Override
        public void doLayout() {
            float[] w = columns(getWidth());
            float y = 0;
            for (List<Text> row : rows) {
                float h = rowHeight(row, w), x = 0;
                for (int c = 0; c < row.size(); c++) {
                    Text t = row.get(c);
                    float tw = w[c] - 2 * PAD_X, natural = Math.min(tw, t.getPreferredSize().width());
                    Align a = table.align().get(c);
                    float off = a == Align.RIGHT ? tw - natural : a == Align.CENTER ? (tw - natural) / 2 : 0;
                    t.setBounds(x + PAD_X + off, y + PAD_Y, a == Align.LEFT ? tw : natural, h - 2 * PAD_Y);
                    x += w[c];
                }
                y += h;
            }
        }

        @Override
        protected float computeHeightForWidth(float width) {
            float[] w = columns(width);
            float h = 0;
            for (List<Text> row : rows) h += rowHeight(row, w);
            return h + 1;
        }

        @Override
        protected Size computePreferredSize() {
            float w = 0;
            for (float v : columns(100_000)) w += v;
            laidW = -1;
            return new Size(w, computeHeightForWidth(w));
        }

        @Override
        public void setBounds(float x, float y, float w, float h) {
            laidW = -1;
            super.setBounds(x, y, w, h);
        }

        @Override
        protected void paint(Graphics g) {
            Theme t = theme();
            float[] w = columns(getWidth());
            float total = 0;
            for (float v : w) total += v;
            float y = 0;
            for (int r = 0; r < rows.size(); r++) {
                float h = rowHeight(rows.get(r), w);
                if (r == 0) g.color(Colors.mix(t.text(), t.windowBackground(), 0.95f)).fillRect(0, 0, total, h);
                g.color(t.separator()).fillRect(0, y + h - (r == 0 ? 0 : 1), total, 1);
                y += h;
            }
        }
    }
}
