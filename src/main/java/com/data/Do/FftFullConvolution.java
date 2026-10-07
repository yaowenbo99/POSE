package com.data.Do;

import org.apache.commons.math3.transform.DftNormalization;
import org.apache.commons.math3.transform.FastFourierTransformer;
import org.apache.commons.math3.transform.TransformType;

public final class FftFullConvolution implements GaussianConvolution {
    private final int width;
    private final int height;
    private final int paddedWidth;
    private final int paddedHeight;
    private final double weight;
    private final double[][] kernelReal;
    private final double[][] kernelImaginary;
    private boolean closed;

    public FftFullConvolution(int width, int height, double bandwidth, double weight) {
        ConvolutionParameters.validate(width, height, bandwidth, weight);
        this.width = width;
        this.height = height;
        this.weight = weight;
        this.paddedWidth = nextPowerOfTwo(2L * width - 1);
        this.paddedHeight = nextPowerOfTwo(2L * height - 1);
        this.kernelReal = new double[paddedWidth][paddedHeight];
        this.kernelImaginary = new double[paddedWidth][paddedHeight];
        double[] gaussianX = new double[width];
        double[] gaussianY = new double[height];
        for (int x = 0; x < width; x++) {
            gaussianX[x] = ConvolutionParameters.gaussian(x, bandwidth);
        }
        for (int y = 0; y < height; y++) {
            gaussianY[y] = ConvolutionParameters.gaussian(y, bandwidth);
        }

        for (int dx = -(width - 1); dx < width; dx++) {
            int x = dx < 0 ? paddedWidth + dx : dx;
            for (int dy = -(height - 1); dy < height; dy++) {
                int y = dy < 0 ? paddedHeight + dy : dy;
                kernelReal[x][y] = gaussianX[Math.abs(dx)] * gaussianY[Math.abs(dy)];
            }
        }
        transform2D(kernelReal, kernelImaginary, TransformType.FORWARD);
    }

    public int getPaddedWidth() {
        return paddedWidth;
    }

    public int getPaddedHeight() {
        return paddedHeight;
    }

    @Override
    public double[][] convolve(RasterGrid grid) {
        if (closed) {
            throw new IllegalStateException("convolution is closed");
        }
        ConvolutionParameters.validateGrid(grid, width, height);
        double[][] result = new double[width][height];
        if (grid.getMass() == 0) {
            return result;
        }
        double[][] real = new double[paddedWidth][paddedHeight];
        double[][] imaginary = new double[paddedWidth][paddedHeight];
        double[][] counts = grid.getCounts();
        for (int x = 0; x < width; x++) {
            System.arraycopy(counts[x], 0, real[x], 0, height);
        }
        transform2D(real, imaginary, TransformType.FORWARD);
        for (int x = 0; x < paddedWidth; x++) {
            for (int y = 0; y < paddedHeight; y++) {
                double a = real[x][y];
                double b = imaginary[x][y];
                double c = kernelReal[x][y];
                double d = kernelImaginary[x][y];
                real[x][y] = a * c - b * d;
                imaginary[x][y] = a * d + b * c;
            }
        }
        transform2D(real, imaginary, TransformType.INVERSE);
        double normalization = weight / grid.getMass();
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                result[x][y] = real[x][y] * normalization;
            }
        }
        return result;
    }

    private static int nextPowerOfTwo(long minimum) {
        if (minimum > (1L << 30)) {
            throw new IllegalArgumentException("padded FFT dimension exceeds primitive-array limits");
        }
        int size = 1;
        while (size < minimum) {
            size <<= 1;
        }
        return size;
    }

    private static void transform2D(double[][] real, double[][] imaginary, TransformType direction) {
        int nx = real.length;
        int ny = real[0].length;
        for (int x = 0; x < nx; x++) {
            FastFourierTransformer.transformInPlace(new double[][]{real[x], imaginary[x]},
                    DftNormalization.STANDARD, direction);
        }
        double[][] column = new double[2][nx];
        for (int y = 0; y < ny; y++) {
            for (int x = 0; x < nx; x++) {
                column[0][x] = real[x][y];
                column[1][x] = imaginary[x][y];
            }
            FastFourierTransformer.transformInPlace(column, DftNormalization.STANDARD, direction);
            for (int x = 0; x < nx; x++) {
                real[x][y] = column[0][x];
                imaginary[x][y] = column[1][x];
            }
        }
    }

    @Override
    public void close() {
        closed = true;
    }
}
