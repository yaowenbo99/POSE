package com.data.Do;

import com.data.Utils.Cancellation;

public final class PixelSet {
    private final int x_res, y_res;
    private final double[][] pixels;

    public PixelSet(int width, int height) {
        if (width < 1 || height < 1) throw new IllegalArgumentException("Positive grid dimensions required");
        x_res = width;
        y_res = height;
        pixels = new double[width][];
        for (int x = 0; x < width; x++) {
            Cancellation.check();
            pixels[x] = new double[height];
        }
    }
    public int getX_res() { return x_res; }
    public int getY_res() { return y_res; }
    public double[][] getPixels() { return pixels; }
    public void addDensity(int x, int y, double delta) {
        double next = pixels[x][y] + delta;
        if (!Double.isFinite(next)) throw new ArithmeticException("Nonfinite density");
        pixels[x][y] = next;
    }
    public PixelSet copy() {
        PixelSet result = new PixelSet(x_res, y_res);
        for (int x = 0; x < x_res; x++) {
            Cancellation.check();
            System.arraycopy(pixels[x], 0, result.pixels[x], 0, y_res);
        }
        return result;
    }
}
