package com.data.Utils;
import java.util.Locale;
public final class Interpolation {
    private Interpolation() {}
    @FunctionalInterface
    public interface PixelVisitor { void visit(int x, int y); }
    public static void interpolate(int x1, int y1, int x2, int y2, String method, PixelVisitor visitor) {
        if (method == null || visitor == null) throw new IllegalArgumentException("Method and visitor required");
        switch (method.trim().toLowerCase(Locale.ROOT)) {
            case "bresenham": bresenhamLine(x1, y1, x2, y2, visitor); break;
            case "linear": linearInterpolation(x1, y1, x2, y2, visitor); break;
            default: throw new IllegalArgumentException("Unknown interpolation: " + method);
        }
    }
    public static void bresenhamLine(int x1, int y1, int x2, int y2, PixelVisitor visitor) {
        if (x1 == x2 && y1 == y2) return;
        long dx = Math.abs((long) x2 - x1), dy = Math.abs((long) y2 - y1);
        int sx = x2 > x1 ? 1 : -1, sy = y2 > y1 ? 1 : -1, x = x1, y = y1;
        if (dx > dy) {
            long error = dx / 2;
            while (x != x2) {
                Cancellation.check(); visitor.visit(x, y); error -= dy;
                if (error < 0) { y += sy; error += dx; }
                x += sx;
            }
        } else {
            long error = dy / 2;
            while (y != y2) {
                Cancellation.check(); visitor.visit(x, y); error -= dx;
                if (error < 0) { x += sx; error += dy; }
                y += sy;
            }
        }
        visitor.visit(x2, y2);
    }
    public static void linearInterpolation(int x1, int y1, int x2, int y2, PixelVisitor visitor) {
        long length = Math.max(Math.abs((long) x2 - x1), Math.abs((long) y2 - y1));
        for (long i = 0; i <= length; i++) {
            Cancellation.check(); double t = length == 0 ? 0 : i / (double) length;
            visitor.visit((int) Math.round((1-t)*x1+t*x2), (int) Math.round((1-t)*y1+t*y2));
        }
    }
}
