package dev.skui.render;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontMetrics;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PaintStrokeCap;
import io.github.humbleui.skija.PaintStrokeJoin;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.PathBuilder;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;

/**
 * A small, Swing-flavoured drawing API over a Skija {@link Canvas}. Components paint through this;
 * {@link #canvas()} stays available for anything the wrapper does not cover.
 */
public final class Graphics {

    private final Canvas canvas;
    private final Paint paint = new Paint().setAntiAlias(true);
    private Font font = Fonts.defaultFont();

    public Graphics(Canvas canvas) {
        this.canvas = canvas;
    }

    public Canvas canvas() { return canvas; }

    public Graphics color(int argb) { paint.setColor(argb); return this; }

    public Graphics strokeWidth(float w) { paint.setStrokeWidth(w); return this; }

    public Graphics font(Font f) { this.font = f; return this; }

    public Font font() { return font; }

    public int save() { return canvas.save(); }

    public void restore(int count) { canvas.restoreToCount(count); }

    public void translate(float dx, float dy) { canvas.translate(dx, dy); }

    public void clipRect(float x, float y, float w, float h) { canvas.clipRect(Rect.makeXYWH(x, y, w, h)); }

    public void clear(int argb) { canvas.clear(argb); }

    public void fillRect(float x, float y, float w, float h) {
        canvas.drawRect(Rect.makeXYWH(x, y, w, h), paint.setMode(PaintMode.FILL));
    }

    public void drawRect(float x, float y, float w, float h) {
        canvas.drawRect(Rect.makeXYWH(x, y, w, h), paint.setMode(PaintMode.STROKE));
    }

    public void fillRoundRect(float x, float y, float w, float h, float r) {
        canvas.drawRRect(RRect.makeXYWH(x, y, w, h, r), paint.setMode(PaintMode.FILL));
    }

    public void drawRoundRect(float x, float y, float w, float h, float r) {
        canvas.drawRRect(RRect.makeXYWH(x, y, w, h, r), paint.setMode(PaintMode.STROKE));
    }

    public void drawCircle(float cx, float cy, float r) {
        canvas.drawCircle(cx, cy, r, paint.setMode(PaintMode.STROKE));
    }

    /** Draws a connected stroke through {@code xy} pairs (round caps/joins), e.g. checkmarks and chevrons. */
    public void drawPolyline(float... xy) {
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(xy[0], xy[1]);
            for (int i = 2; i + 1 < xy.length; i += 2) pb.lineTo(xy[i], xy[i + 1]);
            try (Path p = pb.build()) {
                canvas.drawPath(p, paint.setMode(PaintMode.STROKE).setStrokeCap(PaintStrokeCap.ROUND).setStrokeJoin(PaintStrokeJoin.ROUND));
            }
        }
        paint.setStrokeCap(PaintStrokeCap.BUTT).setStrokeJoin(PaintStrokeJoin.MITER);
    }

    /** Fills a closed polygon. */
    public void fillPolygon(float... xy) {
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(xy[0], xy[1]);
            for (int i = 2; i + 1 < xy.length; i += 2) pb.lineTo(xy[i], xy[i + 1]);
            pb.closePath();
            try (Path p = pb.build()) {
                canvas.drawPath(p, paint.setMode(PaintMode.FILL));
            }
        }
    }

    public void clipRoundRect(float x, float y, float w, float h, float r) {
        canvas.clipRRect(RRect.makeXYWH(x, y, w, h, r), true);
    }

    /** Paints everything until the matching {@link #restore} at {@code alpha} opacity (e.g. disabled controls). */
    public int pushOpacity(float alpha) {
        try (Paint p = new Paint().setAlphaf(alpha)) {
            return canvas.saveLayer((Rect) null, p);
        }
    }

    /** Baseline that vertically centres the current font's text in a box of height {@code h} at {@code y}. */
    public float centeredBaseline(float y, float h) {
        FontMetrics m = font.getMetrics();
        return y + (h - (m.getDescent() - m.getAscent())) / 2 - m.getAscent();
    }

    /** Draws text with an ellipsis if it exceeds {@code maxWidth}. */
    public void drawStringClipped(String text, float x, float y, float maxWidth) {
        if (stringWidth(text) <= maxWidth) { drawString(text, x, y); return; }
        String ell = "…";
        int n = text.length();
        while (n > 0 && stringWidth(text.substring(0, n) + ell) > maxWidth) n--;
        drawString(n == 0 ? "" : text.substring(0, n) + ell, x, y);
    }

    public void fillCircle(float cx, float cy, float r) {
        canvas.drawCircle(cx, cy, r, paint.setMode(PaintMode.FILL));
    }

    public void drawLine(float x0, float y0, float x1, float y1) {
        canvas.drawLine(x0, y0, x1, y1, paint.setMode(PaintMode.STROKE));
    }

    /** Draws text with its baseline at {@code y}. */
    public void drawString(String text, float x, float y) {
        canvas.drawString(text, x, y, font, paint.setMode(PaintMode.FILL));
    }

    public float stringWidth(String text) {
        return font.measureTextWidth(text, paint);
    }
}
