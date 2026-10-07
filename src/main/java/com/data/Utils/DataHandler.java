package com.data.Utils;
import java.util.Arrays;
public final class DataHandler {
    private final double[][] dataset;
    private final double[] minima, maxima;
    private final int width, height;
    public DataHandler(double[][] dataset, int width, int height) {
        if (dataset == null || dataset.length == 0 || dataset[0] == null || dataset[0].length < 2 || width < 1 || height < 1)
            throw new IllegalArgumentException("Nonempty data with at least two columns and positive resolution required");
        this.dataset = dataset; this.width = width; this.height = height;
        int dimensions = dataset[0].length;
        minima = new double[dimensions]; maxima = new double[dimensions];
        Arrays.fill(minima, Double.POSITIVE_INFINITY); Arrays.fill(maxima, Double.NEGATIVE_INFINITY);
        for (double[] row : dataset) {
            Cancellation.check();
            if (row == null || row.length != dimensions) throw new IllegalArgumentException("Ragged data");
            for (int j = 0; j < dimensions; j++) {
                if (!Double.isFinite(row[j])) throw new IllegalArgumentException("Nonfinite data");
                minima[j] = Math.min(minima[j], row[j]); maxima[j] = Math.max(maxima[j], row[j]);
            }
        }
    }
    public Double[] getDimensionMaxMin(int dimension) { return new Double[]{maxima[dimension], minima[dimension]}; }
    public int mapY(int row, int dimension) {
        double low = minima[dimension], high = maxima[dimension];
        if (low == high || height == 1) return 0;
        double range = high - low;
        double ratio = Double.isFinite(range) ? (dataset[row][dimension] - low) / range
                : (dataset[row][dimension] / 2.0 - low / 2.0) / (high / 2.0 - low / 2.0);
        return Math.max(0, Math.min(height - 1, (int) ((height - 1) * ratio)));
    }
    public int[] getMappingCoor(int row, int dimension) {
        return new int[]{(int) ((long) (width - 1) * dimension / (minima.length - 1)), mapY(row, dimension)};
    }
}
