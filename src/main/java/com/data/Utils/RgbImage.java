package com.data.Utils;


import com.data.Do.Pixel;
import com.data.Do.PixelSet;
import lombok.Data;

import java.util.Set;


@Data
public class RgbImage {
    int x_res, y_res;
    Set<Integer> xInfo;

    public RgbImage(int x_res, int y_res, Set<Integer> xInfo) {
        this.x_res = x_res;
        this.y_res = y_res;
        this.xInfo = xInfo;
    }

    public double[][] transferDenistyToMatrix(PixelSet pixelSet) {

        double[][] normValues = new double[y_res][x_res];

        for (int i = 0; i < x_res; i++) {
            for (int j = 0; j < y_res; j++) {
                Pixel pixel = pixelSet.getPixels()[i][j];
                double density = pixel.getDensity();
                if (density == 0.0) {
                    continue;
                }
                normValues[j][i] = density;
            }
        }
        return normValues;
    }

}
