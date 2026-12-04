package dev.skui.core;

/** An application window (Swing's JFrame). Closing the last one exits the app (see {@link Skui#setExitOnLastWindowClosed}). */
public class Frame extends Window {
    public Frame(String title) { super(title); }

    public Frame(String title, Component content) {
        super(title);
        setContent(content);
    }

    /** A menu bar shown under the title bar (any component; usually a {@code MenuBar}). */
    public void setMenuBar(Component menuBar) { root.setMenuBar(menuBar); }

    public Component getMenuBar() { return root.getMenuBar(); }
}
