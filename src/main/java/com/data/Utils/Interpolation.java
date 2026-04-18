package com.data.Utils;


import com.data.Do.Pixel;

import java.util.ArrayList;
import java.util.List;

public final class Interpolation {
    private Interpolation() {
    }

    public static List<Pixel> interpolate(int x1, int y1, int x2, int y2, String method) {

        if (method == null) {
            throw new IllegalArgumentException("method is not to be none");
        }
        String m = method.trim().toLowerCase();

        switch (m) {
            case "bresenham":
                return bresenhamLine(x1, y1, x2, y2);
            case "linear":
                return linearInterpolation(x1, y1, x2, y2);
            default:
                throw new IllegalArgumentException("Please check the interpolation method");
        }
    }

    public static List<Pixel> bresenhamLine(int x1, int y1, int x2, int y2) {

        List<Pixel> points = new ArrayList<>();
        if (x1 == x2 && y1 == y2) return points;

        int dx = Math.abs(x2 - x1);
        int dy = Math.abs(y2 - y1);
        int sx = (x2 > x1) ? 1 : -1;
        int sy = (y2 > y1) ? 1 : -1;
        int x = x1, y = y1;

        if (dx > dy) {
            int err = dx / 2;
            while (x != x2) {
                points.add(new Pixel(x, y));
                err -= dy;
                if (err < 0) {
                    y += sy;
                    err += dx;
                }
                x += sx;
            }
        } else {
            int err = dy / 2;
            while (y != y2) {
                points.add(new Pixel(x, y));
                err -= dx;
                if (err < 0) {
                    x += sx;
                    err += dy;
                }
                y += sy;
            }
        }
        points.add(new Pixel(x2, y2));
        return points;
    }


    public static List<Pixel> linearInterpolation(int x1, int y1, int x2, int y2) {

        int L = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        List<Pixel> points = new ArrayList<>(L + 1);

        for (int i = 0; i <= L; i++) {
            double t = (L != 0) ? (i / (double) L) : 0.0;
            int x = (int) Math.round((1 - t) * x1 + t * x2);
            int y = (int) Math.round((1 - t) * y1 + t * y2);
            points.add(new Pixel(x, y));
        }
        return points;
    }
}
