package dev.skui.demo;

import dev.skui.platform.WindowSpec;
import dev.skui.platform.headless.HeadlessPlatform;
import dev.skui.platform.headless.HeadlessWindow;
import dev.skui.render.Graphics;
import dev.skui.render.RenderContext;
import io.github.humbleui.skija.Data;
import io.github.humbleui.skija.EncoderPNG;
import io.github.humbleui.skija.Image;

import java.nio.file.Files;
import java.nio.file.Path;

/** Phase 0 milestone: draw a mock UI through the full platform → render stack and save it as PNG. */
public final class HeadlessSnapshotDemo {

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args.length > 0 ? args[0] : "build/skui-phase0.png");
        try (HeadlessPlatform platform = new HeadlessPlatform()) {
            HeadlessWindow window = platform.createWindow(WindowSpec.of("Skui", 480, 300), (w, e) -> {}, 2f);
            try (RenderContext ctx = new RenderContext(window)) {
                ctx.frame(HeadlessSnapshotDemo::paint);
                try (Image img = ctx.surface().makeImageSnapshot()) {
                    Data data = EncoderPNG.encode(img);
                    Files.createDirectories(out.toAbsolutePath().getParent());
                    Files.write(out, data.getBytes());
                }
            }
        }
        System.out.println("Wrote " + out.toAbsolutePath());
    }

    static void paint(Graphics g) {
        g.clear(0xFFF6F6F8);
        // Fake title bar
        g.color(0xFFE4E4E9).fillRect(0, 0, 480, 36);
        g.color(0xFF1C1C21).drawString("Skui — phase 0", 14, 23);
        // Card
        g.color(0xFFFFFFFF).fillRoundRect(24, 60, 432, 200, 12);
        g.color(0xFFD8D8DE).strokeWidth(1).drawRoundRect(24.5f, 60.5f, 431, 199, 12);
        g.color(0xFF1C1C21).drawString("Hello from Skia, drawn via our own platform SPI.", 44, 96);
        // Button
        g.color(0xFF3B6EF5).fillRoundRect(44, 200, 120, 36, 8);
        String label = "Click me";
        g.color(0xFFFFFFFF).drawString(label, 44 + (120 - g.stringWidth(label)) / 2, 223);
        // Checkbox
        g.color(0xFF3B6EF5).fillRoundRect(190, 208, 20, 20, 4);
        g.color(0xFFFFFFFF).strokeWidth(2.5f).drawLine(195, 218, 199, 222);
        g.drawLine(199, 222, 206, 213);
        g.color(0xFF1C1C21).drawString("Remember me", 220, 223);
    }
}
