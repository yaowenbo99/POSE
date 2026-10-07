package com.data.Do;

import java.util.LinkedHashMap;
import java.util.Map;


public final class Ifgt {
    private final int width, height;
    private final double h, weight, epsilon, scale, s, range, eta;
    private final Integer requestedClusters;
    private final Map<String, Object> diagnostic = new LinkedHashMap<>();
    private int[] centerX = new int[0], centerY = new int[0];
    private double[] radiusPixels = new double[0];
    private IfgtExpansion[] expansions = new IfgtExpansion[0];
    private double cutoffPixels;
    private boolean prepared;

    public Ifgt(int width, int height, double h, double weight, double epsilon) {
        this(width, height, h, weight, epsilon, null);
    }

    public Ifgt(int width, int height, double h, double weight, double epsilon, Integer requestedClusters) {
        if (width <= 0 || height <= 0 || (long)width * height > Integer.MAX_VALUE)
            throw new IllegalArgumentException("IFGT requires positive raster dimensions within array range");
        requirePositive(h, "bandwidth"); requirePositive(weight, "weight"); requirePositive(epsilon, "epsilon");
        if (requestedClusters != null && requestedClusters <= 0)
            throw new IllegalArgumentException("IFGT requested clusters must be positive");
        this.width = width; this.height = height; this.h = h; this.weight = weight; this.epsilon = epsilon;
        this.requestedClusters = requestedClusters;
        scale = Math.max(1.0, Math.max(width - 1.0, height - 1.0));
        s = (h / scale) * Math.sqrt(2);
        requirePositive(s, "normalized bandwidth");
        range = Math.hypot(width - 1.0, height - 1.0) / scale;

        eta = Math.min(epsilon / weight, 0.5);
        requirePositive(eta, "representable relative epsilon");
    }

    public void prepare(RasterGrid grid) {
        prepared = false;
        if (grid == null || grid.getWidth() != width || grid.getHeight() != height)
            throw new IllegalArgumentException("IFGT raster dimensions must match construction");
        long start = System.nanoTime();
        diagnostic.clear();
        expansions = new IfgtExpansion[0]; centerX = new int[0]; centerY = new int[0]; radiusPixels = new double[0];
        double[][] counts = grid.getCounts();
        int sourceCount = 0;
        for (int x = 0; x < width; x++) for (int y = 0; y < height; y++) if (counts[x][y] > 0) sourceCount++;
        if (requestedClusters != null && sourceCount > 0 && requestedClusters > sourceCount)
            throw new IllegalArgumentException("IFGT requested clusters " + requestedClusters
                    + " exceeds nonzero source count " + sourceCount);
        checkMemory(sourceCount, 0, 1);
        int[] sourceX = new int[sourceCount], sourceY = new int[sourceCount];
        double[] sourceWeight = new double[sourceCount];
        int index = 0;
        for (int x = 0; x < width; x++) for (int y = 0; y < height; y++) if (counts[x][y] > 0) {
            sourceX[index] = x; sourceY[index] = y;

            sourceWeight[index] = (counts[x][y] / (double)grid.getMass()) * weight;
            index++;
        }
        diagnostic.put("source_compaction_seconds", secondsSince(start));
        start = System.nanoTime();
        double cutoff = Math.min(range, s * Math.sqrt(-Math.log(eta)));
        IfgtParameters parameters = requestedClusters == null && sourceCount > 1
                ? IfgtParameters.select(sourceCount, range, s, eta) : null;
        int k = parameters == null ? sourceCount : parameters.k;
        if (requestedClusters != null && sourceCount > 0) k = requestedClusters;
        if (parameters != null) cutoff = parameters.cutoff;
        cutoffPixels = cutoff * scale;
        diagnostic.put("parameter_selection_seconds", secondsSince(start));
        start = System.nanoTime();
        IfgtClustering clusters = sourceCount == 0 ? null : new IfgtClustering(sourceX, sourceY, k);
        centerX = new int[k]; centerY = new int[k]; radiusPixels = new double[k];
        double maxRadius = 0;
        if (clusters != null) {
            for (int c = 0; c < k; c++) { centerX[c] = sourceX[clusters.centers[c]]; centerY[c] = sourceY[clusters.centers[c]]; }
            for (int i = 0; i < sourceCount; i++) {
                int c = clusters.assignment[i];
                radiusPixels[c] = Math.max(radiusPixels[c], Math.sqrt(clusters.nearestSquared[i]));
                maxRadius = Math.max(maxRadius, radiusPixels[c]);
            }
        }
        diagnostic.put("clustering_seconds", secondsSince(start));
        start = System.nanoTime();
        int p = IfgtParameters.order(maxRadius / scale, cutoff, s, eta);
        checkMemory(sourceCount, k, p);
        expansions = new IfgtExpansion[k];
        for (int c = 0; c < k; c++) expansions[c] = new IfgtExpansion(p);
        for (int i = 0; i < sourceCount; i++) {
            int c = clusters.assignment[i];
            expansions[c].add(((sourceX[i] - (double)centerX[c]) / scale) / s,
                    ((sourceY[i] - (double)centerY[c]) / scale) / s, sourceWeight[i]);
        }
        diagnostic.put("coefficient_seconds", secondsSince(start));
        diagnostic.put("source_count", sourceCount);
        diagnostic.put("source_mass", grid.getMass());
        diagnostic.put("cluster_selection_mode", requestedClusters == null ? "auto" : "manual");
        diagnostic.put("requested_clusters", requestedClusters);
        diagnostic.put("K", k);
        diagnostic.put("p", p);
        diagnostic.put("terms_per_cluster", IfgtParameters.terms(p));
        diagnostic.put("max_cluster_radius_pixels", maxRadius);
        diagnostic.put("cutoff_radius_pixels", cutoffPixels);
        diagnostic.put("normalized_bandwidth", s);
        diagnostic.put("normalization_length_pixels", scale);
        diagnostic.put("normalized_domain_range", range);
        diagnostic.put("requested_absolute_epsilon", epsilon);
        diagnostic.put("effective_relative_epsilon", eta);
        diagnostic.put("epsilon_policy", "eta=min(epsilon/weight,0.5); global p recomputed from actual maximum radius");
        diagnostic.put("parameter_selection_policy", requestedClusters == null
                ? "CS-TR-4767 Algorithm 1, d=2; exact cost minimum; ties lower K"
                : "user-specified K; automatic parameter search skipped; p from actual maximum radius");
        diagnostic.put("cluster_selection_policy", "exact farthest-first; first source and all ties x/y lexicographic; earlier center wins assignment ties");
        diagnostic.put("clustering_index", "static balanced 2D kd tree with exact node maximum nearest distance pruning");
        diagnostic.put("target_neighbor_policy", "center-to-raster scatter within closed circle cutoff+actual cluster radius");
        diagnostic.put("cluster_assignment_distance_evaluations", clusters == null ? 0L : clusters.distanceEvaluations);
        diagnostic.put("cluster_tree_node_visits", clusters == null ? 0L : clusters.nodeVisits);
        diagnostic.put("parameter_candidate_count", requestedClusters != null ? 0 : parameters == null ? sourceCount : parameters.candidates);
        diagnostic.put("estimated_p", requestedClusters != null ? null : parameters == null ? 1 : parameters.estimatedOrder);
        diagnostic.put("estimated_parameter_cost", requestedClusters != null ? null : parameters == null ? 0.0 : parameters.estimatedCost);
        diagnostic.put("taylor_relative_error_bound", maxRadius == 0 ? 0.0 : Math.exp(IfgtParameters.logBound(p, maxRadius / scale, cutoff, s)));
        diagnostic.put("neighbor_evaluation_total", 0L);
        diagnostic.put("neighbor_evaluation_max", 0);
        diagnostic.put("evaluation_seconds", 0.0);
        diagnostic.put("single_threaded", true);
        prepared = true;
    }

    public double[][] evaluate() {
        if (!prepared) throw new IllegalStateException("prepare the IFGT raster before evaluation");
        long start = System.nanoTime();
        double[][] result = new double[width][height];
        double[][] correction = new double[width][height];
        int[] neighbors = new int[width * height];
        long total = 0; int maximum = 0;
        for (int c = 0; c < expansions.length; c++) {
            double radius = cutoffPixels + radiusPixels[c];
            double radiusSquared = radius * radius;
            int minX = (int)Math.max(0, Math.ceil(centerX[c] - radius));
            int maxX = (int)Math.min(width - 1, Math.floor(centerX[c] + radius));
            for (int x = minX; x <= maxX; x++) {
                double dx = x - (double)centerX[c];

                double dyMax = Math.sqrt(Math.max(0, radiusSquared - dx * dx));
                int minY = (int)Math.max(0, Math.ceil(centerY[c] - dyMax));
                int maxY = (int)Math.min(height - 1, Math.floor(centerY[c] + dyMax));
                for (int y = minY; y <= maxY; y++) {
                    double dy = y - (double)centerY[c];
                    if (dx * dx + dy * dy > radiusSquared) continue;
                    double value = expansions[c].evaluate((dx / scale) / s, (dy / scale) / s);
                    double term = value - correction[x][y];
                    double next = result[x][y] + term;
                    if (!Double.isFinite(next)) throw new IllegalArgumentException("IFGT density exceeded finite range");
                    correction[x][y] = (next - result[x][y]) - term;
                    result[x][y] = next;
                    total++;
                    int count = ++neighbors[x * height + y];
                    maximum = Math.max(maximum, count);
                }
            }
        }
        diagnostic.put("neighbor_evaluation_total", total);
        diagnostic.put("neighbor_evaluation_max", maximum);
        diagnostic.put("evaluation_seconds", secondsSince(start));
        return result;
    }

    public Map<String, Object> diagnostics() { return new LinkedHashMap<>(diagnostic); }

    private void checkMemory(int sourceCount, int k, int p) {


        long bytes = estimateWorkingMemoryBytes(width, height, sourceCount, k, p);
        long limit = Math.min(1024L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 2);
        if (bytes > limit) throw new IllegalArgumentException("IFGT estimated working memory " + bytes
                + " exceeds guarded budget " + limit + " bytes");
        diagnostic.put("estimated_working_memory_bytes", bytes);
        diagnostic.put("working_memory_limit_bytes", limit);
    }
    static long estimateWorkingMemoryBytes(int width, int height, int sourceCount, int k, int p) {
        return 20L * width * height + 64L * width + 256L + 100L * sourceCount
                + (long)k * (16L * IfgtParameters.terms(p) + 96L * p + 128);
    }

    private static double secondsSince(long start) { return (System.nanoTime() - start) / 1e9; }
    private static void requirePositive(double value, String name) {
        if (!(value > 0) || !Double.isFinite(value)) throw new IllegalArgumentException("IFGT " + name + " must be finite and positive");
    }
}
