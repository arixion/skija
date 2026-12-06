package dev.skui.core;

import dev.skui.core.geom.Size;

import java.util.ArrayList;
import java.util.List;

/**
 * Components that live in the window's title bar, at its left: the menu bar first, then app buttons added
 * with {@link #addLeading} (e.g. a sidebar toggle). The frame still draws the title (centred, kept clear of
 * these) and the window buttons; empty parts of the bar remain a native drag area.
 *
 * <p>The menu bar gets whatever width is left after the other components, the window buttons and a minimum
 * room for the title; a {@code MenuBar} that does not fit collapses into a hamburger menu.
 */
public final class TitleBar extends Container {
    /** Width kept free at the right for the window buttons. */
    public static final float WINDOW_BUTTONS_WIDTH = 96;
    /** Room kept for the title before the menu bar starts collapsing. */
    public static final float MIN_TITLE_WIDTH = 140;
    static final float INSET = 6, GAP = 2;

    private Component menuBar;
    private final List<Component> leading = new ArrayList<>();
    private Component title;
    private java.util.function.DoubleSupplier titleX;

    TitleBar() { setClipChildren(true); }

    void setMenuBar(Component mb) {
        if (menuBar != null) remove(menuBar);
        menuBar = mb;
        if (mb != null) add(mb, null, 0);
        revalidate();
    }

    public Component getMenuBar() { return menuBar; }

    /** Adds a component after the menu bar (left to right). Keep them compact: the bar is 32 px tall. */
    public void addLeading(Component c) {
        leading.add(c);
        add(c);
        revalidate();
    }

    public void removeLeading(Component c) {
        if (leading.remove(c)) {
            remove(c);
            revalidate();
        }
    }

    public List<Component> getLeading() { return List.copyOf(leading); }

    /**
     * Shows {@code c} (e.g. the open document's name) from {@code x} (UI units from the window's left, read at each
     * layout) towards the window buttons; null removes it. Revalidate the title bar when {@code x} changes.
     */
    public void setTitle(Component c, java.util.function.DoubleSupplier x) {
        if (title != null) remove(title);
        title = c;
        titleX = x;
        if (c != null) add(c);
        revalidate();
    }

    /** Where the title component starts, or NaN when there is none showing. */
    public float titleX() { return title != null && title.isVisible() ? title.x : Float.NaN; }

    /** Right edge of the last visible component (0 if none): the frame starts its own text after this. */
    public float leadingWidth() {
        float right = 0;
        for (Component c : getComponents()) if (c != title && c.isVisible() && c.width > 0) right = Math.max(right, c.x + c.width);
        return right;
    }

    @Override
    protected Size computePreferredSize() { return new Size(getWidth(), getHeight()); }

    @Override
    public void doLayout() {
        float h = getHeight();
        float others = 0;
        for (Component c : leading) if (c.isVisible()) others += c.getPreferredSize().width() + GAP;
        float x = INSET;
        if (menuBar != null && menuBar.isVisible()) {
            Size pref = menuBar.getPreferredSize();
            float available = getWidth() - WINDOW_BUTTONS_WIDTH - MIN_TITLE_WIDTH - INSET - others;
            // all of it, or (when it does not fit) its minimum, which for a MenuBar is the collapsed hamburger
            float w = available >= pref.width() ? pref.width() : menuBar.getMinimumSize().width();
            float mh = Math.min(pref.height(), h - 4);
            menuBar.setBounds(x, (h - mh) / 2, w, mh);
            x += w + GAP;
        }
        for (Component c : leading) {
            if (!c.isVisible()) continue;
            Size p = c.getPreferredSize();
            float ch = Math.min(p.height(), h - 4);
            c.setBounds(x, (h - ch) / 2, p.width(), ch);
            x += p.width() + GAP;
        }
        if (title != null && title.isVisible()) {
            float tx = Math.max(x, (float) titleX.getAsDouble());
            Size p = title.getPreferredSize();
            float th = Math.min(p.height(), h - 4);
            title.setBounds(tx, (h - th) / 2, Math.max(0, Math.min(p.width(), getWidth() - WINDOW_BUTTONS_WIDTH - tx)), th);
        }
    }
}
