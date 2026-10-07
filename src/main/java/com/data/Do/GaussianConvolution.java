package com.data.Do;


public interface GaussianConvolution extends AutoCloseable {
    double[][] convolve(RasterGrid grid);

    @Override
    void close();
}
