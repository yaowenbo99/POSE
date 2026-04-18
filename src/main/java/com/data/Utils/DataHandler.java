package com.data.Utils;

public class DataHandler {
    private int n, m;
    private double[][] dataset;
    private int x_res, y_res;

    public DataHandler(double[][] dataset, int x_res, int y_res) {
        this.dataset = dataset;
        this.x_res = x_res;
        this.y_res = y_res;
        this.n = dataset.length;
        this.m = dataset[0].length;
    }

    public Double[] getDimensionMaxMin(int j) {

        Double gammaMin = null;
        Double gammaMax = null;
        // Get values for j-th colomn data
        for (int i = 0; i < dataset.length; i++) {
            if (gammaMin == null || dataset[i][j] < gammaMin) {
                gammaMin = dataset[i][j];
            }
            if (gammaMax == null || dataset[i][j] > gammaMax) {
                gammaMax = dataset[i][j];
            }
        }
        Double[] maxMinValues = new Double[2];
        maxMinValues[0] = gammaMax;
        maxMinValues[1] = gammaMin;
        return maxMinValues;
    }

    public int[] getMappingCoor(int i, int j) {

        double[] dataPoint = dataset[i];
        Double[] maxMinValue = getDimensionMaxMin(j);
        Double maxValue = maxMinValue[0];
        Double minValue = maxMinValue[1];
        int xCoord = (x_res - 1) * j / (m - 1);
        double yCoor = (y_res - 1) * (dataPoint[j] - minValue) / (maxValue - minValue);
        int yCoord = (int) yCoor;
        return new int[]{xCoord, yCoord};
    }


}
