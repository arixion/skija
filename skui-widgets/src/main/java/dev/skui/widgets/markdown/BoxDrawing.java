package dev.skui.widgets.markdown;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PaintStrokeCap;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.PathBuilder;

/**
 * Draws box-drawing (U+2500–257F) and block (U+2580–259F) characters as shapes filling their text cell, the way
 * terminals do. Font glyphs for these sit at fractional pixels and leave faint seams between neighbours; here every
 * edge is snapped to a device pixel, so lines and blocks join exactly.
 */
final class BoxDrawing {
    private BoxDrawing() {}

    static boolean handles(int c) { return c >= 0x2500 && c <= 0x259F; }

    /**
     * Arm weights for U+2500–257F as "up right down left": 0 none, 1 light, 2 heavy, 3 double. Dashes, arcs and
     * diagonals ('-') are drawn separately.
     */
    private static final String[] ARMS = (
            "0101 0202 1010 2020 - - - - - - - - "                    // 2500 ─ ━ │ ┃ ┄ ┅ ┆ ┇ ┈ ┉ ┊ ┋
            + "0110 0210 0120 0220 0011 0012 0021 0022 "              // 250C ┌ ┍ ┎ ┏ ┐ ┑ ┒ ┓
            + "1100 1200 2100 2200 1001 1002 2001 2002 "              // 2514 └ ┕ ┖ ┗ ┘ ┙ ┚ ┛
            + "1110 1210 2110 1120 2120 2210 1220 2220 "              // 251C ├ ┝ ┞ ┟ ┠ ┡ ┢ ┣
            + "1011 1012 2011 1021 2021 2012 1022 2022 "              // 2524 ┤ ┥ ┦ ┧ ┨ ┩ ┪ ┫
            + "0111 0112 0211 0212 0121 0122 0221 0222 "              // 252C ┬ ┭ ┮ ┯ ┰ ┱ ┲ ┳
            + "1101 1102 1201 1202 2101 2102 2201 2202 "              // 2534 ┴ ┵ ┶ ┷ ┸ ┹ ┺ ┻
            + "1111 1112 1211 1212 2111 1121 2121 2112 "              // 253C ┼ ┽ ┾ ┿ ╀ ╁ ╂ ╃
            + "2211 1122 1221 2212 1222 2122 2221 2222 "              // 2544 ╄ ╅ ╆ ╇ ╈ ╉ ╊ ╋
            + "- - - - "                                              // 254C ╌ ╍ ╎ ╏
            + "0303 3030 0310 0130 0330 0013 0031 0033 "              // 2550 ═ ║ ╒ ╓ ╔ ╕ ╖ ╗
            + "1300 3100 3300 1003 3001 3003 1310 3130 "              // 2558 ╘ ╙ ╚ ╛ ╜ ╝ ╞ ╟
            + "3330 1013 3031 3033 0313 0131 0333 1303 "              // 2560 ╠ ╡ ╢ ╣ ╤ ╥ ╦ ╧
            + "3101 3303 1313 3131 3333 "                             // 2568 ╨ ╩ ╪ ╫ ╬
            + "- - - - - - - "                                        // 256D ╭ ╮ ╯ ╰ ╱ ╲ ╳
            + "0001 1000 0100 0010 0002 2000 0200 0020 0201 1020 0102 2010" // 2574 ╴ ╵ ╶ ╷ ╸ ╹ ╺ ╻ ╼ ╽ ╾ ╿
    ).split(" ");

    static {
        if (ARMS.length != 0x80) throw new AssertionError("box table has " + ARMS.length + " entries");
    }

    /** Paints {@code c} in the cell (x, y, w, h) (local coordinates) in {@code color}. */
    static void paint(Canvas canvas, int c, float x, float y, float w, float h, int color) {
        new Cell(canvas, x, y, w, h, color).draw(c);
    }

    /** One cell, worked in whole device pixels. */
    private static final class Cell {
        final Canvas canvas;
        final float sx, sy, tx, ty;
        final int x0, y0, x1, y1, cx, cy, light;
        final int color;

        Cell(Canvas canvas, float x, float y, float w, float h, int color) {
            this.canvas = canvas;
            float[] m = canvas.getLocalToDeviceAsMatrix33().getMat();
            sx = m[0]; tx = m[2]; sy = m[4]; ty = m[5];
            x0 = Math.round(x * sx + tx); x1 = Math.round((x + w) * sx + tx);
            y0 = Math.round(y * sy + ty); y1 = Math.round((y + h) * sy + ty);
            cx = Math.round((x + w / 2) * sx + tx);
            cy = Math.round((y + h / 2) * sy + ty);
            light = Math.max(1, Math.round((x1 - x0) / 8f));
            this.color = color;
        }

        /** Fills device rows/columns [ax, bx) × [ay, by). */
        void fill(int ax, int ay, int bx, int by) { fill(ax, ay, bx, by, color); }

        void fill(int ax, int ay, int bx, int by, int argb) {
            if (bx <= ax || by <= ay) return;
            try (Paint p = new Paint().setColor(argb).setAntiAlias(false)) {
                canvas.drawRect(io.github.humbleui.types.Rect.makeLTRB((ax - tx) / sx, (ay - ty) / sy, (bx - tx) / sx, (by - ty) / sy), p);
            }
        }

        int thick(int weight) { return weight == 2 ? light * 2 : light; }

        void draw(int c) {
            if (c >= 0x2580) { block(c); return; }
            String arms = ARMS[c - 0x2500];
            if (arms.equals("-")) { special(c); return; }
            lines(arms.charAt(0) - '0', arms.charAt(1) - '0', arms.charAt(2) - '0', arms.charAt(3) - '0');
        }

        // ---- lines: each arm runs from the centre to an edge ---------------------------------------

        void lines(int u, int r, int d, int l) {
            int g = light, gh = (g + 1) / 2;
            // double lines: two light lines with a light gap; positions of the two rows / columns
            int upTop = cy - light - gh, upBot = cy - gh, loTop = cy + g - gh, loBot = loTop + light;   // horizontal pair
            int lfL = cx - light - gh, lfR = cx - gh, rtL = cx + g - gh, rtR = rtL + light;          // vertical pair
            int perpV = Math.max(u == 3 ? 0 : thick(u) * (u > 0 ? 1 : 0), d == 3 ? 0 : thick(d) * (d > 0 ? 1 : 0));
            int perpH = Math.max(l == 3 ? 0 : thick(l) * (l > 0 ? 1 : 0), r == 3 ? 0 : thick(r) * (r > 0 ? 1 : 0));
            int vStart = cx - perpV / 2, vEnd = vStart + perpV;      // the vertical single/heavy line's columns
            int hStart = cy - perpH / 2, hEnd = hStart + perpH;      // the horizontal single/heavy line's rows
            boolean dblV = u == 3 || d == 3, dblH = l == 3 || r == 3;

            // right
            if (r == 3) {
                int defStart = perpV > 0 ? vStart : cx;
                fill(u == 3 ? rtL : d == 3 ? lfL : defStart, upTop, x1, upBot);
                fill(d == 3 ? rtL : u == 3 ? lfL : defStart, loTop, x1, loBot);
            } else if (r > 0) {
                int t = thick(r), top = cy - t / 2;
                fill(dblV ? rtL : perpV > 0 ? vStart : cx, top, x1, top + t);
            }
            // left
            if (l == 3) {
                int defEnd = perpV > 0 ? vEnd : cx;
                fill(x0, upTop, u == 3 ? lfR : d == 3 ? rtR : defEnd, upBot);
                fill(x0, loTop, d == 3 ? lfR : u == 3 ? rtR : defEnd, loBot);
            } else if (l > 0) {
                int t = thick(l), top = cy - t / 2;
                fill(x0, top, dblV ? lfR : perpV > 0 ? vEnd : cx, top + t);
            }
            // up
            if (u == 3) {
                int defEnd = perpH > 0 ? hEnd : cy;
                fill(lfL, y0, lfR, l == 3 ? upBot : r == 3 ? loBot : defEnd);
                fill(rtL, y0, rtR, r == 3 ? upBot : l == 3 ? loBot : defEnd);
            } else if (u > 0) {
                int t = thick(u), left = cx - t / 2;
                fill(left, y0, left + t, dblH ? upBot : perpH > 0 ? hEnd : cy);
            }
            // down
            if (d == 3) {
                int defStart = perpH > 0 ? hStart : cy;
                fill(lfL, l == 3 ? loTop : r == 3 ? upTop : defStart, lfR, y1);
                fill(rtL, r == 3 ? loTop : l == 3 ? upTop : defStart, rtR, y1);
            } else if (d > 0) {
                int t = thick(d), left = cx - t / 2;
                fill(left, dblH ? loTop : perpH > 0 ? hStart : cy, left + t, y1);
            }
        }

        /** Dashed lines, rounded corners, diagonals. */
        void special(int c) {
            switch (c) {
                case 0x2504 -> dashes(true, 1, 3);  case 0x2505 -> dashes(true, 2, 3);
                case 0x2506 -> dashes(false, 1, 3); case 0x2507 -> dashes(false, 2, 3);
                case 0x2508 -> dashes(true, 1, 4);  case 0x2509 -> dashes(true, 2, 4);
                case 0x250A -> dashes(false, 1, 4); case 0x250B -> dashes(false, 2, 4);
                case 0x254C -> dashes(true, 1, 2);  case 0x254D -> dashes(true, 2, 2);
                case 0x254E -> dashes(false, 1, 2); case 0x254F -> dashes(false, 2, 2);
                case 0x256D -> arc(1, 1);   // ╭ right and down
                case 0x256E -> arc(-1, 1);  // ╮ left and down
                case 0x256F -> arc(-1, -1); // ╯ left and up
                case 0x2570 -> arc(1, -1);  // ╰ right and up
                case 0x2571 -> stroke(new PathBuilder().moveTo(x1, y0).lineTo(x0, y1));
                case 0x2572 -> stroke(new PathBuilder().moveTo(x0, y0).lineTo(x1, y1));
                case 0x2573 -> stroke(new PathBuilder().moveTo(x1, y0).lineTo(x0, y1).moveTo(x0, y0).lineTo(x1, y1));
                default -> {}
            }
        }

        void dashes(boolean horizontal, int weight, int n) {
            int t = thick(weight);
            int len = horizontal ? x1 - x0 : y1 - y0, start = horizontal ? x0 : y0;
            for (int i = 0; i < n; i++) {
                int a = start + Math.round(i * len / (float) n), b = start + Math.round((i + 0.6f) * len / n);
                if (horizontal) fill(a, cy - t / 2, b, cy - t / 2 + t);
                else fill(cx - t / 2, a, cx - t / 2 + t, b);
            }
        }

        /** A quarter circle joining the arms in directions (hx, 0) and (0, vy), through the cell centre's corner. */
        void arc(int hx, int vy) {
            float rad = Math.min(x1 - x0, y1 - y0) / 2f;
            float ccx = cx + 0.5f * (light % 2), ccy = cy + 0.5f * (light % 2); // the centre of an odd-width line
            float ex = hx > 0 ? x1 : x0, ey = vy > 0 ? y1 : y0;
            stroke(new PathBuilder()
                    .moveTo(ex, ccy).lineTo(ccx + hx * rad, ccy)
                    .quadTo(ccx, ccy, ccx, ccy + vy * rad)
                    .lineTo(ccx, ey));
        }

        /** Strokes a path given in device pixels, light weight, anti-aliased. */
        void stroke(PathBuilder pb) {
            int save = canvas.save();
            canvas.resetMatrix();
            try (pb; Path p = pb.build(); Paint paint = new Paint().setColor(color).setAntiAlias(true)
                    .setMode(PaintMode.STROKE).setStrokeWidth(light).setStrokeCap(PaintStrokeCap.BUTT)) {
                canvas.drawPath(p, paint);
            } finally {
                canvas.restoreToCount(save);
            }
        }

        // ---- blocks ---------------------------------------------------------------------------------

        void block(int c) {
            int w = x1 - x0, h = y1 - y0;
            switch (c) {
                case 0x2580 -> fill(x0, y0, x1, y0 + Math.round(h / 2f));                      // ▀
                case 0x2588 -> fill(x0, y0, x1, y1);                                           // █
                case 0x2590 -> fill(x0 + Math.round(w / 2f), y0, x1, y1);                     // ▐
                case 0x2591 -> fill(x0, y0, x1, y1, shade(0.25f));                             // ░
                case 0x2592 -> fill(x0, y0, x1, y1, shade(0.5f));                              // ▒
                case 0x2593 -> fill(x0, y0, x1, y1, shade(0.75f));                             // ▓
                case 0x2594 -> fill(x0, y0, x1, y0 + Math.round(h / 8f));                      // ▔
                case 0x2595 -> fill(x1 - Math.round(w / 8f), y0, x1, y1);                     // ▕
                default -> {
                    if (c >= 0x2581 && c <= 0x2587) fill(x0, y1 - Math.round(h * (c - 0x2580) / 8f), x1, y1); // ▁…▇
                    else if (c >= 0x2589 && c <= 0x258F) fill(x0, y0, x0 + Math.round(w * (0x2590 - c) / 8f), y1); // ▉…▏
                    else quadrants(switch (c) {
                        case 0x2596 -> 4; case 0x2597 -> 8; case 0x2598 -> 1; case 0x2599 -> 13; case 0x259A -> 9;
                        case 0x259B -> 7; case 0x259C -> 11; case 0x259D -> 2; case 0x259E -> 6; default -> 14;
                    });
                }
            }
        }

        int shade(float a) { return (Math.round(((color >>> 24) & 0xFF) * a) << 24) | (color & 0xFFFFFF); }

        /** Quadrant blocks: 1 upper left, 2 upper right, 4 lower left, 8 lower right. */
        void quadrants(int mask) {
            int mx = x0 + Math.round((x1 - x0) / 2f), my = y0 + Math.round((y1 - y0) / 2f);
            if ((mask & 1) != 0) fill(x0, y0, mx, my);
            if ((mask & 2) != 0) fill(mx, y0, x1, my);
            if ((mask & 4) != 0) fill(x0, my, mx, y1);
            if ((mask & 8) != 0) fill(mx, my, x1, y1);
        }
    }
}
