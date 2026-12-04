package dev.skui.widgets;

import dev.skui.core.dnd.DragData;
import dev.skui.core.dnd.DropHandler;
import dev.skui.core.layout.FlexLayout;
import dev.skui.core.layout.LayoutManager;
import dev.skui.core.theme.Colors;
import dev.skui.core.theme.Metrics;
import dev.skui.core.theme.Theme;
import dev.skui.render.Graphics;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PathEffect;
import io.github.humbleui.types.RRect;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * An area that takes things dragged in from other applications (by default: files and folders). It holds
 * ordinary children like a {@link Panel}. At rest it shows a hairline border; while an accepted drag hovers
 * over it, it is tinted with the theme's {@code dropTarget} colour and gets a dashed border.
 */
public class DropZone extends Panel {
    private Predicate<DragData> accepts = DragData::hasFiles;
    private Consumer<DragData> onDrop = d -> {};

    public DropZone() { this(FlexLayout.column(Metrics.GAP)); }

    public DropZone(LayoutManager layout) {
        super(layout);
        setDropHandler(new DropHandler() {
            @Override public boolean canAccept(DragData drag) { return isEnabled() && accepts.test(drag); }
            @Override public void drop(DragData drop) { onDrop.accept(drop); }
        });
    }

    /** Which drags to take (default: those carrying files or folders). */
    public DropZone accepts(Predicate<DragData> p) { accepts = p; return this; }

    /** Called with the dropped data; {@link DragData#files()} lists dropped files and folders. */
    public DropZone onDrop(Consumer<DragData> c) { onDrop = c; return this; }

    @Override
    protected void paint(Graphics g) {
        Theme t = theme();
        float w = getWidth(), h = getHeight(), r = Metrics.RADIUS + 2;
        if (!isDropActive()) {
            g.color(t.separator()).strokeWidth(1).drawRoundRect(0.5f, 0.5f, w - 1, h - 1, r);
            return;
        }
        int c = t.dropTarget();
        g.color(Colors.withAlpha(c, t.isDark() ? 0x2E : 0x24)).fillRoundRect(0, 0, w, h, r);
        try (PathEffect dash = PathEffect.makeDash(new float[]{6, 4}, 0);
             Paint p = new Paint().setAntiAlias(true).setMode(PaintMode.STROKE).setStrokeWidth(1.5f).setColor(c).setPathEffect(dash)) {
            g.canvas().drawRRect(RRect.makeXYWH(0.75f, 0.75f, w - 1.5f, h - 1.5f, r), p);
        }
    }
}
