package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.Frame;
import dev.skui.core.RootPane;
import dev.skui.core.Skui;
import dev.skui.core.event.KeyEvent;
import dev.skui.platform.Keys;
import dev.skui.platform.PlatformEvent.Mods;
import dev.skui.platform.PlatformEvent.MouseButton;
import dev.skui.platform.headless.HeadlessPlatform;

/** Drives a real Frame on the headless platform: layout, paint, pointer and keyboard input. */
final class Harness implements AutoCloseable {
    final HeadlessPlatform platform = new HeadlessPlatform();
    final Frame frame;

    Harness(Component content) {
        Skui.init(platform);
        Skui.setExitOnLastWindowClosed(false);
        frame = new Frame("test", content);
        frame.setSize(600, 400);
        frame.show();
        render();
    }

    RootPane root() { return frame.getRootPane(); }

    void render() {
        frame.frameWindow().repaint();
        platform.flushFrames();
    }

    void click(Component c) { click(c, c.getWidth() / 2, c.getHeight() / 2, 0); }

    void click(Component c, float lx, float ly, int mods) {
        render();
        float x = c.rootX() + lx, y = c.rootY() + ly;
        root().pointerMoved(x, y, mods);
        root().pointerButton(x, y, MouseButton.LEFT, true, mods);
        root().pointerButton(x, y, MouseButton.LEFT, false, mods);
        render();
    }

    void key(int keySym) { key(keySym, 0); }

    void key(int keySym, int mods) {
        root().key(new KeyEvent(KeyEvent.Type.PRESSED, keySym, null, false, mods));
        root().key(new KeyEvent(KeyEvent.Type.RELEASED, keySym, null, false, mods));
        render();
    }

    void ctrl(char c) { key(c, Mods.CTRL); }

    void type(String s) {
        for (int i = 0; i < s.length(); i++) root().key(new KeyEvent(KeyEvent.Type.TYPED, 0, String.valueOf(s.charAt(i)), false, 0));
        render();
    }

    void tab() { key(Keys.TAB); }

    @Override
    public void close() {
        frame.close();
        platform.close();
    }
}
