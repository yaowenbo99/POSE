package com.data.Do;

import lombok.Data;

@Data
public class PixelSet {
    private int x_res, y_res;
    private Pixel[][] pixels;

    public PixelSet(int x_res, int y_res) {
        this.x_res = x_res;
        this.y_res = y_res;
        this.pixels = new Pixel[x_res][y_res];

        for (int i = 0; i < x_res; i++) {
            for (int j = 0; j < y_res; j++) {
                this.pixels[i][j] = new Pixel(i, j);
            }
        }
    }
}
