package dev.skui.demo;

import dev.skui.core.Skui;
import dev.skui.platform.Appearance;
import dev.skui.platform.headless.HeadlessPlatform;
import io.github.humbleui.skija.EncoderPNG;
import io.github.humbleui.skija.Image;

import java.nio.file.Files;
import java.nio.file.Path;

/** Renders every gallery tab headlessly to build/gallery/*.png (light and dark) for visual checks and CI. */
public final class GallerySnapshot {
    public static void main(String[] args) throws Exception {
        Path out = Path.of(args.length > 0 ? args[0] : "build/gallery");
        Files.createDirectories(out);
        for (Appearance.ColorScheme scheme : new Appearance.ColorScheme[]{Appearance.ColorScheme.LIGHT, Appearance.ColorScheme.DARK}) {
            try (HeadlessPlatform p = new HeadlessPlatform()) {
                p.setAppearance(new Appearance(scheme, 0, false));
                Skui.init(p);
                Skui.setExitOnLastWindowClosed(false);
                WidgetGallery g = new WidgetGallery();
                g.frame().show();
                new dev.skui.core.ProcessMonitor().attach(g.frame(), 1000);
                for (int i = 0; i < g.tabs.getTabCount(); i++) {
                    g.tabs.select(i);
                    g.frame().frameWindow().repaint();
                    p.advance(50);
                    p.flushFrames();
                    try (Image img = g.frame().frameWindow().renderContext().surface().makeImageSnapshot()) {
                        Path f = out.resolve(String.format("%s-%d.png", scheme.name().toLowerCase(), i + 1));
                        Files.write(f, EncoderPNG.encode(img).getBytes());
                        System.out.println("Wrote " + f.toAbsolutePath());
                    }
                }
                g.frame().close();
            }
        }
    }
}
