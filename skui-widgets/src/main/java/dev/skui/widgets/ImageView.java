package dev.skui.widgets;

import dev.skui.core.Component;
import dev.skui.core.geom.Size;
import dev.skui.core.icon.Icon;
import dev.skui.core.theme.Metrics;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.FilterMipmap;
import io.github.humbleui.skija.FilterMode;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.MipmapMode;
import io.github.humbleui.types.Rect;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Displays a bitmap (PNG, JPEG, WebP, GIF…) scaled to fit, fill, or at its natural size. */
public class ImageView extends Component {
    public enum Scale { FIT, FILL, NONE, STRETCH }

    private Image image;
    private Scale scale = Scale.FIT;
    private float radius;

    public ImageView() {}

    public ImageView(Image image) { this.image = image; }

    public static ImageView of(Path file) {
        try { return new ImageView(Image.makeDeferredFromEncodedBytes(Files.readAllBytes(file))); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public static ImageView of(byte[] encoded) { return new ImageView(Image.makeDeferredFromEncodedBytes(encoded)); }

    public Image getImage() { return image; }

    public void setImage(Image img) { image = img; revalidate(); repaint(); }

    public ImageView scale(Scale s) { scale = s; repaint(); return this; }

    public ImageView cornerRadius(float r) { radius = r; repaint(); return this; }

    /** Uses an image as an {@link Icon} of the given size. */
    public static Icon icon(Image img, float size) {
        return new Icon() {
            @Override public float width() { return size; }
            @Override public float height() { return size; }
            @Override public void paint(Graphics g, float x, float y, int color) {
                g.canvas().drawImageRect(img, Rect.makeXYWH(x, y, size, size));
            }
        };
    }

    @Override
    protected Size computePreferredSize() {
        return image == null ? new Size(64, 64) : new Size(image.getWidth(), image.getHeight());
    }

    @Override
    protected Size computeMinimumSize() { return new Size(16, 16); }

    @Override
    protected void paint(Graphics g) {
        if (image == null) {
            g.color(theme().trackBackground()).fillRoundRect(0, 0, getWidth(), getHeight(), Metrics.RADIUS);
            return;
        }
        float iw = image.getWidth(), ih = image.getHeight(), w = getWidth(), h = getHeight();
        float sx = w / iw, sy = h / ih;
        float s = switch (scale) { case FIT -> Math.min(sx, sy); case FILL -> Math.max(sx, sy); default -> 1; };
        float dw = scale == Scale.STRETCH ? w : iw * s, dh = scale == Scale.STRETCH ? h : ih * s;
        float x = (w - dw) / 2, y = (h - dh) / 2;
        int save = g.save();
        if (radius > 0) g.clipRoundRect(0, 0, w, h, radius); else g.clipRect(0, 0, w, h);
        g.canvas().drawImageRect(image, Rect.makeWH(iw, ih), Rect.makeXYWH(x, y, dw, dh),
                new FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true);
        g.restore(save);
    }
}
