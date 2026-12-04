package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Container;
import dev.skui.core.ScrollHost;
import dev.skui.core.event.ScrollEvent;
import dev.skui.core.geom.Rect;
import dev.skui.core.geom.Size;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;

/**
 * Scrolls a single view component inside a clipped viewport, with scroll bars that appear as needed.
 * Mouse wheel and touchpad scrolling bubble up from the view; focused descendants are scrolled into view.
 */
public class ScrollPane extends Container implements ScrollHost {
    public enum Policy { AS_NEEDED, ALWAYS, NEVER }

    private final Container viewport = new Container();
    private Component view;
    private final ScrollBar vbar = new ScrollBar(Orientation.VERTICAL), hbar = new ScrollBar(Orientation.HORIZONTAL);
    private Policy vpolicy = Policy.AS_NEEDED, hpolicy = Policy.AS_NEEDED;
    private boolean bordered = true, trackWidth, trackHeight;
    private final List<Runnable> scrollListeners = new ArrayList<>();
    private float viewportW, viewportH;

    public ScrollPane() { this(null); }

    public ScrollPane(Component view) {
        add(viewport);
        add(vbar);
        add(hbar);
        vbar.onChange(v -> applyOffset());
        hbar.onChange(v -> applyOffset());
        setView(view);
    }

    public Component getView() { return view; }

    public void setView(Component v) {
        if (view != null) viewport.remove(view);
        view = v;
        if (v != null) viewport.add(v);
        vbar.setValue(0);
        hbar.setValue(0);
        revalidate();
    }

    public ScrollPane policies(Policy horizontal, Policy vertical) { hpolicy = horizontal; vpolicy = vertical; revalidate(); return this; }

    /** Draw an input-style border around the pane (default true). */
    public ScrollPane bordered(boolean b) { bordered = b; revalidate(); return this; }

    /** Force the view to the viewport width (no horizontal scrolling), e.g. for wrapping content. */
    public ScrollPane trackWidth(boolean b) { trackWidth = b; revalidate(); return this; }

    public ScrollPane trackHeight(boolean b) { trackHeight = b; revalidate(); return this; }

    public ScrollBar verticalBar() { return vbar; }

    public ScrollBar horizontalBar() { return hbar; }

    public float scrollX() { return hbar.getValue(); }

    public float scrollY() { return vbar.getValue(); }

    public void scrollTo(float x, float y) { hbar.setValue(x); vbar.setValue(y); }

    public void onScrolled(Runnable r) { scrollListeners.add(r); }

    private boolean stickToBottom, pendingBottom;

    /** While scrolled to the bottom, stay there as the view grows (chat transcripts, logs). */
    public ScrollPane stickToBottom(boolean b) { stickToBottom = b; return this; }

    /** Scrolls to the end now and again after the next layout (content may still be growing). */
    public void scrollToBottom() {
        pendingBottom = true;
        vbar.setValue(vbar.getMaximum());
        revalidate();
    }

    public boolean isAtBottom() { return vbar.getValue() >= vbar.getMaximum() - vbar.getExtent() - 4; }

    public float viewportWidth() { return viewportW; }

    public float viewportHeight() { return viewportH; }

    private float inset() { return bordered ? 1 : 0; }

    @Override
    protected Size computePreferredSize() {
        Size p = view != null ? view.getPreferredSize() : Size.ZERO;
        float b = 2 * inset();
        float w = Math.min(p.width(), 480), h = Math.min(p.height(), maxPreferredHeight);
        if (vpolicy == Policy.ALWAYS || p.height() > h) w += Metrics.SCROLLBAR;
        if (hpolicy == Policy.ALWAYS || (p.width() > w && !trackWidth)) h += Metrics.SCROLLBAR;
        return new Size(w + b, h + b);
    }

    @Override
    protected Size computeMinimumSize() { return new Size(48, 48); }

    /** Max preferred viewport height (preferred size grows with content up to this). */
    private float maxPreferredHeight = 320;

    public ScrollPane maxPreferredHeight(float h) { maxPreferredHeight = h; revalidate(); return this; }

    @Override
    protected float computeHeightForWidth(float width) {
        if (view == null || !trackWidth) return getPreferredSize().height();
        float b = 2 * inset();
        return Math.min(view.heightForWidth(width - b), maxPreferredHeight) + b;
    }

    @Override
    public void doLayout() {
        float in = inset();
        float w = getWidth() - 2 * in, h = getHeight() - 2 * in;
        Size p = view != null ? view.getPreferredSize() : Size.ZERO;
        if (trackWidth && view != null) p = new Size(p.width(), view.heightForWidth(w));
        boolean needV = vpolicy == Policy.ALWAYS || (vpolicy == Policy.AS_NEEDED && !trackHeight && p.height() > h);
        if (needV && trackWidth && view != null) p = new Size(p.width(), view.heightForWidth(w - Metrics.SCROLLBAR));
        float vw = w - (needV ? Metrics.SCROLLBAR : 0);
        boolean needH = hpolicy == Policy.ALWAYS || (hpolicy == Policy.AS_NEEDED && !trackWidth && p.width() > vw);
        float vh = h - (needH ? Metrics.SCROLLBAR : 0);
        if (!needV && vpolicy == Policy.AS_NEEDED && !trackHeight && p.height() > vh) {
            needV = true;
            vw = w - Metrics.SCROLLBAR;
        }
        viewportW = Math.max(0, vw);
        viewportH = Math.max(0, vh);
        viewport.setBounds(in, in, viewportW, viewportH);
        vbar.setVisible(needV);
        hbar.setVisible(needH);
        vbar.setBounds(in + vw, in, Metrics.SCROLLBAR, vh);
        hbar.setBounds(in, in + vh, vw, Metrics.SCROLLBAR);
        if (view != null) {
            float viewW = trackWidth ? viewportW : Math.max(p.width(), viewportW);
            float viewH = trackHeight ? viewportH : Math.max(p.height(), viewportH);
            view.setSize(viewW, viewH);
            boolean wasAtBottom = isAtBottom();
            vbar.setRange(viewportH, viewH);
            if (pendingBottom || (stickToBottom && wasAtBottom)) vbar.setValue(viewH);
            pendingBottom = false;
            hbar.setRange(viewportW, viewW);
            vbar.setUnitIncrement(40);
            applyOffset();
        }
    }

    private void applyOffset() {
        if (view == null) return;
        view.setLocation(-hbar.getValue(), -vbar.getValue());
        for (Runnable r : List.copyOf(scrollListeners)) r.run();
        repaint();
    }

    @Override
    protected void onScroll(ScrollEvent e) {
        float dx = e.dx(), dy = e.dy();
        if (e.isShift() && dx == 0) { dx = dy; dy = 0; }
        boolean used = false;
        if (dy != 0 && vbar.isVisible()) {
            float before = vbar.getValue();
            vbar.setValue(before + dy * 2.5f);
            used = vbar.getValue() != before;
        }
        if (dx != 0 && hbar.isVisible()) {
            float before = hbar.getValue();
            hbar.setValue(before + dx * 2.5f);
            used |= hbar.getValue() != before;
        }
        if (used || (dy != 0 && vbar.isVisible()) || (dx != 0 && hbar.isVisible())) e.consume();
    }

    @Override
    public void scrollToVisible(Component target, Rect r) {
        if (view == null) return;
        float x = r.x(), y = r.y();
        for (Component c = target; c != null && c != view; c = c.getParent()) { x += c.getX(); y += c.getY(); }
        if (!view.isAncestorOf(target)) return;
        float sy = vbar.getValue(), sx = hbar.getValue();
        if (y < sy) sy = y; else if (y + r.height() > sy + viewportH) sy = y + r.height() - viewportH;
        if (x < sx) sx = x; else if (x + r.width() > sx + viewportW) sx = x + r.width() - viewportW;
        vbar.setValue(sy);
        hbar.setValue(sx);
        // nested scroll panes: keep bubbling
        for (Container p = getParent(); p != null; p = p.getParent()) {
            if (p instanceof ScrollHost sh) { sh.scrollToVisible(this, new Rect(0, 0, getWidth(), getHeight())); break; }
        }
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        if (bordered) g.color(t.inputBackground()).fillRoundRect(0, 0, getWidth(), getHeight(), Metrics.RADIUS);
    }

    @Override
    protected void paintOverlay(Graphics g) {
        if (!bordered) return;
        Theme t = theme();
        boolean focused = view != null && view.hasFocusWithin() && view.isFocusable();
        if (focused) g.color(t.accent()).strokeWidth(1.5f).drawRoundRect(0.75f, 0.75f, getWidth() - 1.5f, getHeight() - 1.5f, Metrics.RADIUS);
        else g.color(t.inputBorder()).strokeWidth(1).drawRoundRect(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, Metrics.RADIUS);
    }
}
