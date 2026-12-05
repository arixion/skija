package dev.skui.widgets;

import dev.skui.core.Popup;
import dev.skui.core.RootPane;
import dev.skui.core.event.KeyEvent;
import dev.skui.core.event.MouseEvent;
import dev.skui.core.event.ScrollEvent;
import dev.skui.core.geom.Insets;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icons;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.platform.Keys;
import dev.skui.render.Graphics;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/** Drop-down choice (Swing's JComboBox / Qt's QComboBox), with keyboard selection while closed. */
public class ComboBox<T> extends AbstractButton {
    private final List<T> items = new ArrayList<>();
    private int selectedIndex = -1;
    private Function<T, String> textOf = Objects::toString;
    private final List<Consumer<T>> listeners = new ArrayList<>();
    private String placeholder = "";
    private Popup popup;

    @SafeVarargs
    @SuppressWarnings("varargs")
    public ComboBox(T... items) { this(List.of(items)); }

    public ComboBox(List<T> items) {
        super("", null);
        this.items.addAll(items);
        if (!items.isEmpty()) selectedIndex = 0;
    }

    public ComboBox<T> textOf(Function<T, String> f) { textOf = f; revalidate(); return this; }

    public ComboBox<T> placeholder(String p) { placeholder = p; repaint(); return this; }

    public List<T> getItems() { return List.copyOf(items); }

    public void setItems(List<T> list) {
        items.clear();
        items.addAll(list);
        selectedIndex = items.isEmpty() ? -1 : 0;
        revalidate();
        fire();
    }

    public int getSelectedIndex() { return selectedIndex; }

    public T getSelectedItem() { return selectedIndex < 0 ? null : items.get(selectedIndex); }

    public void setSelectedIndex(int i) {
        if (i < -1 || i >= items.size() || i == selectedIndex) return;
        selectedIndex = i;
        repaint();
        fire();
    }

    public void setSelectedItem(T item) { setSelectedIndex(items.indexOf(item)); }

    public void onSelect(Consumer<T> l) { listeners.add(l); }

    private void fire() { T s = getSelectedItem(); for (Consumer<T> l : List.copyOf(listeners)) l.accept(s); }

    private String text(T t) { return t == null ? "" : textOf.apply(t); }

    public boolean isPopupOpen() { return popup != null && popup.isOpen(); }

    public void showPopup() {
        RootPane root = getRootPane();
        if (root == null || items.isEmpty() || isPopupOpen()) return;
        ListView<T> list = new ListView<>(items).textOf(textOf).activateOnClick(true);
        if (selectedIndex >= 0) list.setSelectedIndex(selectedIndex);
        list.onActivate(item -> { setSelectedItem(item); hidePopup(); });
        ScrollPane sp = new ScrollPane(list).bordered(false).trackWidth(true);
        Panel box = new Panel(new dev.skui.core.layout.BorderLayout()) {
            @Override protected Size computePreferredSize() {
                return new Size(list.getPreferredSize().width() + 8, Math.min(items.size(), 10) * Metrics.ROW_HEIGHT + 8);
            }
            @Override protected void paint(Graphics g) {
                g.color(theme().popupBackground()).fillRoundRect(0, 0, getWidth(), getHeight(), Metrics.RADIUS);
            }
        };
        box.setPadding(Insets.of(4));
        box.add(sp);
        popup = root.showPopup(box, this, boundsInRoot(), Popup.Placement.BELOW, getWidth());
        popup.keyTarget(list).onClose(() -> { popup = null; repaint(); });
        if (selectedIndex >= 0) list.setSelectedIndex(selectedIndex);
        repaint();
    }

    public void hidePopup() { if (popup != null) popup.close(); }

    @Override
    protected void toggle() { if (isPopupOpen()) hidePopup(); else showPopup(); }

    @Override
    protected void onMouse(MouseEvent e) {
        if (e.type() == MouseEvent.Type.PRESSED && e.isLeft()) { toggle(); return; }
        if (e.type() == MouseEvent.Type.ENTERED || e.type() == MouseEvent.Type.EXITED) repaint();
    }

    @Override
    protected void onKey(KeyEvent e) {
        if (!e.isPressed()) return;
        switch (e.key()) {
            case Keys.DOWN -> { if (e.isAlt()) showPopup(); else setSelectedIndex(Math.min(items.size() - 1, selectedIndex + 1)); }
            case Keys.UP -> setSelectedIndex(Math.max(0, selectedIndex - 1));
            case Keys.HOME -> setSelectedIndex(items.isEmpty() ? -1 : 0);
            case Keys.END -> setSelectedIndex(items.size() - 1);
            case Keys.SPACE, Keys.ENTER, Keys.F4 -> showPopup();
            default -> { return; }
        }
        e.consume();
    }

    @Override
    protected void onScroll(ScrollEvent e) {
        if (!isFocusOwner() || e.dy() == 0) return;
        setSelectedIndex(Math.max(0, Math.min(items.size() - 1, selectedIndex + (int) Math.signum(e.dy()))));
        e.consume();
    }

    @Override
    protected Size computePreferredSize() {
        float w = Style.textWidth(font(), placeholder);
        for (T t : items) w = Math.max(w, Style.textWidth(font(), text(t)));
        return new Size((float) Math.ceil(w + 44), Metrics.CONTROL_HEIGHT);
    }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        Style.controlSurface(g, t, getWidth(), getHeight(), Metrics.RADIUS, isHovered(), isPopupOpen() || keyPressed);
        T sel = getSelectedItem();
        int fg = Style.textColor(this);
        if (sel != null) Style.textClipped(g, font(), fg, text(sel), 10, 0, getHeight(), getWidth() - 40);
        else Style.text(g, font(), t.disabledText(), placeholder, 10, 0, getHeight());
        Icons.CHEVRON_DOWN.paint(g, getWidth() - 24, (getHeight() - 16) / 2, isEnabledInHierarchy() ? t.secondaryText() : t.disabledText());
        Style.focusRing(g, this, Metrics.RADIUS);
    }
}
