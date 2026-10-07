package com.data.Do;

final class ConvolutionParameters {
    private ConvolutionParameters() {
    }

    static void validate(int width, int height, double bandwidth, double weight) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("convolution dimensions must be positive");
        }
        requirePositiveFinite(bandwidth, "bandwidth");
        requirePositiveFinite(weight, "weight");
    }

    static void requirePositiveFinite(double value, String name) {
        if (!Double.isFinite(value) || value <= 0) {
            throw new IllegalArgumentException(name + " must be finite and positive");
        }
    }

    static void validateGrid(RasterGrid grid, int width, int height) {
        if (grid == null || grid.getWidth() != width || grid.getHeight() != height) {
            throw new IllegalArgumentException("raster dimensions must match the prepared convolution");
        }
    }

    static double gaussian(int displacement, double bandwidth) {

        double scaled = displacement / bandwidth;
        return Math.exp(-0.5 * scaled * scaled);
    }
}
