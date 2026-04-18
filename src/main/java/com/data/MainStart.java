package com.data;

import com.data.Do.OrderParams;
import com.data.Do.Pixel;
import com.data.Do.PixelSet;
import com.data.Do.Pose;
import com.data.Utils.DataHandler;
import com.data.Utils.DataLoader;
import com.data.Utils.Interpolation;
import lombok.Data;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

@Data
public class MainStart {

    // ---- inputs ----
    int methodId;
    int datasetId;
    int nrows;
    int x_res;
    int y_res;
    String interpolationMethod;

    double errorA;     // absolute error bound epsilon
    double weight;     // kernel weight w

    // Optional dataset override (like your sample)
    String datasetName;   // if not null, override datasetId mapping

    // ---- outputs ----
    Set<Integer> xInfo;

    public MainStart(int methodId,
                     int datasetId,
                     int nrows,
                     int x_res,
                     int y_res,
                     String interpolationMethod,
                     double errorA,
                     double weight) {

        this.methodId = methodId;
        this.datasetId = datasetId;
        this.nrows = nrows;
        this.x_res = x_res;
        this.y_res = y_res;
        this.interpolationMethod = interpolationMethod;
        this.errorA = errorA;
        this.weight = weight;
        this.xInfo = new HashSet<>();
        this.datasetName = null; // user can set externally if needed
    }

    public PixelSet run() {

        // -------------------------
        // 0) Validate
        // -------------------------
        if (methodId != 1 && methodId != 2) {
            throw new IllegalArgumentException("Unknown methodId: " + methodId +
                    " (1=POSE_Taylor, 2=POSE_Chebyshev)");
        }
        if (weight <= 0) throw new IllegalArgumentException("weight must be > 0");
        if (errorA <= 0) throw new IllegalArgumentException("errorA must be > 0");
        if (x_res <= 0 || y_res <= 0) throw new IllegalArgumentException("x_res and y_res must be > 0");
        if (nrows <= 0) throw new IllegalArgumentException("nrows must be > 0");

        // Optional: record parallelism for appendix / reproducibility
        // System.out.println("ForkJoinPool common parallelism = " +
        //         java.util.concurrent.ForkJoinPool.getCommonPoolParallelism());

        // -------------------------
        // 1) Load dataset
        // -------------------------
        double[][] dataset = parseDataset(datasetId, nrows);

        int n = dataset.length;
        int m = dataset[0].length;
        if (m < 2) throw new IllegalArgumentException("Dataset must have at least 2 columns");

        // -------------------------
        // 2) Initialize
        // -------------------------
        PixelSet finalDensityPixelSet = new PixelSet(x_res, y_res);
        DataHandler dataHandler = new DataHandler(dataset, x_res, y_res);

        AtomicInteger interSizeAtomic = new AtomicInteger(0);
        Set<Integer> xInfoConcurrent = Collections.newSetFromMap(new ConcurrentHashMap<>());

        PixelSet[] partialSets = new PixelSet[m - 1];

        // -------------------------
        // 3) Process each axis pair (parallel over j)
        // -------------------------
        IntStream.range(0, m - 1).parallel().forEach(j -> {
            PixelSet localSet = new PixelSet(x_res, y_res);

            int startX = (x_res - 1) * j / (m - 1);
            int endX = (x_res - 1) * (j + 1) / (m - 1);

            xInfoConcurrent.add(startX);
            xInfoConcurrent.add(endX);

            // (a) Build P_j (interpolated pixels for this axis pair)
            List<Pixel> pJ = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int[] startCoor = dataHandler.getMappingCoor(i, j);
                int[] endCoor = dataHandler.getMappingCoor(i, j + 1);
                List<Pixel> pixelList = Interpolation.interpolate(
                        startCoor[0], startCoor[1],
                        endCoor[0], endCoor[1],
                        interpolationMethod
                );
                pJ.addAll(pixelList);
            }
            interSizeAtomic.addAndGet(pJ.size());

            // (b) Scott's rule bandwidth per-axis-pair
            double hPair = doublescottsRuleBandwidth(pJ, startX);

            // (c) Compute POSE parameters per-axis-pair (u, r_c, rho/lambda...)
            OrderParams paramsPair = new OrderParams(methodId, hPair, weight, errorA);

            // (d) Run POSE on this axis pair
            Pose pose = new Pose(methodId, paramsPair, x_res, y_res, pJ, hPair);
            pose.run(localSet, startX, endX, paramsPair);

            partialSets[j] = localSet;
        });

        // -------------------------
        // 4) Merge partial results (single-thread)
        // -------------------------
        for (int j = 0; j < m - 1; j++) {
            PixelSet localSet = partialSets[j];
            if (localSet == null) continue;

            for (int x = 0; x < x_res; x++) {
                for (int y = 0; y < y_res; y++) {
                    double d = localSet.getPixels()[x][y].getDensity();
                    if (d != 0.0) {
                        finalDensityPixelSet.getPixels()[x][y].addDensity(d);
                    }
                }
            }
        }

        // -------------------------
        // 5) Save meta
        // -------------------------
        this.xInfo = xInfoConcurrent;
        return finalDensityPixelSet;
    }

    private double doublescottsRuleBandwidth(List<Pixel> pJ, int startX) {
        int n = pJ.size();
        if (n <= 1) {
            // Fallback bandwidth (avoid crash in tiny cases)
            return 1.0;
        }

        // 1) mean
        double sumX = 0.0, sumY = 0.0;
        for (Pixel p : pJ) {
            sumX += (p.getX() - startX);
            sumY += p.getY();
        }
        double meanX = sumX / n;
        double meanY = sumY / n;

        // 2) sample variance
        double varX = 0.0, varY = 0.0;
        for (Pixel p : pJ) {
            double dx = (p.getX() - startX) - meanX;
            double dy = p.getY() - meanY;
            varX += dx * dx;
            varY += dy * dy;
        }
        varX /= (n - 1);
        varY /= (n - 1);

        double sigmaX = Math.sqrt(varX);
        double sigmaY = Math.sqrt(varY);

        // 3) Scott factor: n^{-1/(d+4)}, d=2 -> n^{-1/6}
        int d = 2;
        double alpha = Math.pow(n, -1.0 / (d + 4)); // -1/6

        // 4) isotropic bandwidth
        double b = 0.6;
        double sigmaAvg = (sigmaX + sigmaY) / 2.0;
        double h = b * alpha * sigmaAvg;

        // Guard rails
        if (Double.isNaN(h) || Double.isInfinite(h)) {
            h = 1.0;
        }
        if (h < 1.0) h = 1.0;

        return h;
    }

    private double[][] parseDataset(int datasetId, int nrows) {
        String fileName;

        if (this.datasetName != null && !this.datasetName.trim().isEmpty()) {
            fileName = this.datasetName.trim();
        } else {
            // please replace with your own configuration
            switch (datasetId) {
                default:
                    fileName = "";
            }
        }

        if (fileName == null || fileName.trim().isEmpty()) {
            throw new IllegalArgumentException("Dataset file path is empty. Please configure datasetId mapping or set datasetName.");
        }

        DataLoader dataLoader = new DataLoader();
        try {
            return dataLoader.loadData(fileName, nrows, null);
        } catch (Exception e) {
            throw new RuntimeException("Failed to load dataset: " + fileName, e);
        }
    }
}