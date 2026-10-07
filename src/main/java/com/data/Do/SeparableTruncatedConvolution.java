package com.data.Do;

import net.imglib2.algorithm.convolution.Convolution;
import net.imglib2.algorithm.convolution.kernel.Kernel1D;
import net.imglib2.algorithm.convolution.kernel.SeparableKernelConvolution;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.img.basictypeaccess.array.DoubleArray;
import net.imglib2.type.numeric.NumericType;
import net.imglib2.type.numeric.real.DoubleType;
import net.imglib2.view.Views;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SeparableTruncatedConvolution implements GaussianConvolution {
    private final int width;
    private final int height;
    private final double weight;
    private final int radius;
    private final ExecutorService executor;
    private final Convolution<NumericType<?>> convolution;
    private boolean closed;

    public SeparableTruncatedConvolution(int width, int height, double bandwidth,
                                         double weight, double epsilon) {
        ConvolutionParameters.validate(width, height, bandwidth, weight);
        ConvolutionParameters.requirePositiveFinite(epsilon, "epsilon");
        if ((long) width * height > Integer.MAX_VALUE - 8L) {
            throw new IllegalArgumentException("raster exceeds ImgLib2 array storage limits");
        }
        double computedRadius = epsilon >= weight ? 0.0 :
                Math.ceil(bandwidth * Math.sqrt(2.0 * (Math.log(weight) - Math.log(epsilon))));
        if (!Double.isFinite(computedRadius) || computedRadius > (Integer.MAX_VALUE - 9L) / 2L) {
            throw new IllegalArgumentException("truncation radius exceeds kernel storage limits");
        }
        this.width = width;
        this.height = height;
        this.weight = weight;
        this.radius = (int) computedRadius;
        double[] halfKernel = new double[radius + 1];
        for (int d = 0; d <= radius; d++) {
            halfKernel[d] = ConvolutionParameters.gaussian(d, bandwidth);
        }
        Kernel1D kernel = Kernel1D.symmetric(halfKernel);
        this.convolution = SeparableKernelConvolution.convolution(kernel, kernel);
        this.executor = Executors.newFixedThreadPool(1);
        try {
            this.convolution.setExecutor(executor);
        } catch (RuntimeException | Error failure) {
            executor.shutdownNow();
            throw failure;
        }
    }

    public int getRadius() {
        return radius;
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
        double[] input = new double[width * height];
        double[] output = new double[input.length];
        double[][] counts = grid.getCounts();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                input[y * width + x] = counts[x][y];
            }
        }
        ArrayImg<DoubleType, DoubleArray> source = ArrayImgs.doubles(input, width, height);
        ArrayImg<DoubleType, DoubleArray> target = ArrayImgs.doubles(output, width, height);
        convolution.process(Views.extendZero(source), target);
        double normalization = weight / grid.getMass();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                result[x][y] = output[y * width + x] * normalization;
            }
        }
        return result;
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            executor.shutdownNow();
        }
    }
}
