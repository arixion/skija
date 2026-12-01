package dev.skui.render;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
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
