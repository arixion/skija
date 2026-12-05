package dev.skui.demo;

import dev.skui.core.theme.Theme;
import dev.skui.core.window.FrameWindow;
import dev.skui.platform.Appearance;
import dev.skui.platform.CursorShape;
import dev.skui.platform.Platform;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.PlatformEvent.MouseButton;
import dev.skui.platform.WindowState;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.EncoderPNG;
import io.github.humbleui.skija.Image;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A window with a fully custom Skui frame that still behaves natively: drag the title bar (snap to
 * screen edges / top to maximize), double-click it, right-click for the window menu, resize from any
 * edge or corner, use Super+arrows.
 *
 * <p>Options: {@code --exit-after-ms N} closes automatically; {@code --snapshot path.png} saves the
 * second frame (used for automated verification).
 */
public final class WindowDemo implements FrameWindow.Content {

    private final ConcurrentLinkedQueue<Runnable> tasks = new ConcurrentLinkedQueue<>();
    private FrameWindow frame;
    private Platform platform;
    private Path snapshot;
    private int frames, clicks;
    private double mx = -1, my = -1;
    private boolean hoverButton, pressedButton, checked = true, hoverCheck;
    private final List<String> log = new ArrayList<>();

    public static void main(String[] args) {
        long exitAfter = -1;
        WindowDemo demo = new WindowDemo();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--exit-after-ms" -> exitAfter = Long.parseLong(args[++i]);
                case "--snapshot" -> demo.snapshot = Path.of(args[++i]);
                default -> throw new IllegalArgumentException("Unknown option " + args[i]);
            }
        }
        try (Platform platform = Platform.load()) {
            System.out.println("Skui platform: " + platform.id());
            demo.platform = platform;
            demo.frame = new FrameWindow(platform, "Skui — custom frame", 600, 360, demo);
            if (exitAfter >= 0) {
                long ms = exitAfter;
                Thread.ofVirtual().start(() -> {
                    try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
                    demo.tasks.add(platform::exit);
                    platform.wakeUp();
                });
            }
            platform.runLoop(() -> { Runnable r; while ((r = demo.tasks.poll()) != null) r.run(); });
            System.out.println("Exited after " + demo.frames + " frames, " + demo.clicks + " clicks");
            demo.frame.close();
        }
    }

    // ---- content events (content-relative coordinates) ---------------------------------------------

    @Override
    public void onThemeChanged(FrameWindow w, Theme t) {
        note("theme → " + (t.isDark() ? "dark" : "light"));
    }

    @Override
    public void onEvent(FrameWindow w, PlatformEvent e) {
        switch (e) {
            case PlatformEvent.MouseMoved m -> {
                mx = m.x();
                my = m.y();
                boolean hb = inButton(mx, my), hc = inCheck(mx, my);
                if (hb != hoverButton || hc != hoverCheck) {
                    hoverButton = hb;
                    hoverCheck = hc;
                    w.setCursor(hb || hc ? CursorShape.POINTER : CursorShape.DEFAULT);
                }
                w.repaint();
            }
            case PlatformEvent.MouseExited x -> { mx = my = -1; hoverButton = hoverCheck = false; w.repaint(); }
            case PlatformEvent.MouseButtonEvent b when b.button() == MouseButton.LEFT -> {
                if (b.pressed()) {
                    pressedButton = inButton(b.x(), b.y());
                } else {
                    if (pressedButton && inButton(b.x(), b.y())) clicks++;
                    if (inCheck(b.x(), b.y())) checked = !checked;
                    pressedButton = false;
                }
                w.repaint();
            }
            case PlatformEvent.StateChanged s -> { note(describe(s.state())); w.repaint(); }
            case PlatformEvent.FocusChanged f -> w.repaint();
            default -> {}
        }
    }

    private void note(String s) {
        log.addFirst(s);
        if (log.size() > 3) log.removeLast();
    }

    private static String describe(WindowState s) {
        List<String> parts = new ArrayList<>();
        if (s.maximized()) parts.add("maximized");
        if (s.fullscreen()) parts.add("fullscreen");
        if (s.tiledLeft()) parts.add("tiled-left");
        if (s.tiledRight()) parts.add("tiled-right");
        if (s.tiledTop()) parts.add("tiled-top");
        if (s.tiledBottom()) parts.add("tiled-bottom");
        if (parts.isEmpty()) parts.add("floating");
        parts.add(s.active() ? "active" : "inactive");
        return String.join(", ", parts);
    }

    private static boolean inButton(double x, double y) { return x >= 16 && x <= 126 && y >= 186 && y <= 214; }

    private static boolean inCheck(double x, double y) { return x >= 142 && x <= 260 && y >= 190 && y <= 210; }

    // ---- painting -----------------------------------------------------------------------------------

    @Override
    public void paint(Graphics g, float w, float h) {
        frames++;
        Theme t = frame.theme();
        g.color(t.text()).drawString("This frame is drawn by Skui, but the window behaves natively.", 16, 18);
        g.color(t.secondaryText());
        float y = 42;
        g.drawString("• Drag the title bar; drop it on a screen edge to snap, or the top to maximize", 16, y);
        g.drawString("• Double-click the title bar · right-click it for the window menu", 16, y += 19);
        g.drawString("• Resize from any edge or corner (also slightly outside the frame)", 16, y += 19);
        g.drawString("• Super+← / → / ↑ tiles and maximizes, Alt+F4 closes", 16, y += 19);

        g.color(t.text()).drawString(String.format("Content %.0f × %.0f @ %.0fx  ·  frames %d  ·  pointer %s",
                w, h, frame.nativeWindow().scale(), frames, mx >= 0 ? String.format("%.0f, %.0f", mx, my) : "—"), 16, y += 30);
        Appearance ap = platform.appearance();
        g.color(t.secondaryText()).drawString(String.format("Theme: %s (system: %s, accent #%06X%s)",
                t.isDark() ? "dark" : "light", ap.colorScheme().name().toLowerCase().replace('_', ' '),
                t.accent() & 0xFFFFFF, ap.highContrast() ? ", high contrast" : ""), 16, y += 19);
        g.color(t.accent()).drawString("State: " + (log.isEmpty() ? describe(frame.nativeWindow().state()) : String.join("  ←  ", log)), 16, y += 19);

        int btn = pressedButton && hoverButton ? t.accentPressed() : hoverButton ? t.accentHover() : t.accent();
        g.color(btn).fillRoundRect(16, 186, 110, 28, 6);
        String label = clicks == 0 ? "Click me" : "Clicked " + clicks + "×";
        g.color(t.onAccent()).drawString(label, 16 + (110 - g.stringWidth(label)) / 2, 204.5f);

        float cx = 142, cy = 192;
        if (checked) {
            g.color(t.accent()).fillRoundRect(cx, cy, 16, 16, 3.5f);
            g.color(t.onAccent()).strokeWidth(2f).drawLine(cx + 4, cy + 8, cx + 7, cy + 11);
            g.drawLine(cx + 7, cy + 11, cx + 12.5f, cy + 4.5f);
        } else {
            g.color(t.controlBackground()).fillRoundRect(cx, cy, 16, 16, 3.5f);
            g.color(hoverCheck ? t.accent() : t.controlBorder()).strokeWidth(1.25f).drawRoundRect(cx + 0.6f, cy + 0.6f, 14.8f, 14.8f, 3.5f);
        }
        g.color(t.text()).drawString("Remember me", cx + 24, cy + 12.5f);

        if (snapshot != null && frames == 2) {
            Path out = snapshot;
            snapshot = null;
            tasks.add(() -> save(out)); // runs after this frame is presented
            platform.wakeUp();
        }
    }

    private void save(Path out) {
        try (Image img = frame.renderContext().surface().makeImageSnapshot()) {
            Files.createDirectories(out.toAbsolutePath().getParent());
            Files.write(out, EncoderPNG.encode(img).getBytes());
            System.out.println("Snapshot: " + out.toAbsolutePath());
        } catch (Exception ex) {
            System.err.println("Snapshot failed: " + ex);
        }
    }
}
