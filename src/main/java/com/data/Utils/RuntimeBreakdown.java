package com.data.Utils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RuntimeBreakdown {
    public static final List<String> COMPONENTS = Collections.unmodifiableList(
            Arrays.asList("Interpolation", "Coefficient", "Prefix-sum", "Density", "Other"));
    public final List<Pair> pairs = new ArrayList<>();
    public long inputReadNs, extremaNs, calculationNs, matrixNs, densityOutputNs, endToEndNs;
    public final boolean parallel;

    public RuntimeBreakdown(boolean parallel) {
        this.parallel = parallel;
    }

    public static final class Breakdown {
        public final long interpolationNs, coefficientNs, prefixSumNs, densityNs, otherNs;

        public Breakdown(long interpolationNs, long coefficientNs, long prefixSumNs, long densityNs, long otherNs) {
            this.interpolationNs = nonnegative(interpolationNs);
            this.coefficientNs = nonnegative(coefficientNs);
            this.prefixSumNs = nonnegative(prefixSumNs);
            this.densityNs = nonnegative(densityNs);
            this.otherNs = nonnegative(otherNs);
        }

        public Map<String, Long> toNanos() {
            Map<String, Long> result = new LinkedHashMap<>();
            result.put("Interpolation", interpolationNs);
            result.put("Coefficient", coefficientNs);
            result.put("Prefix-sum", prefixSumNs);
            result.put("Density", densityNs);
            result.put("Other", otherNs);
            return result;
        }

        public long totalNs() {
            return sum(interpolationNs, coefficientNs, prefixSumNs, densityNs, otherNs);
        }

        public Breakdown plus(Breakdown next) {
            return new Breakdown(sum(interpolationNs, next.interpolationNs), sum(coefficientNs, next.coefficientNs),
                    sum(prefixSumNs, next.prefixSumNs), sum(densityNs, next.densityNs), sum(otherNs, next.otherNs));
        }
    }

    public static final class Pair {
        public final int index, startX, endX;
        public long coordinateMappingNs, rasterizationNs, bandwidthNs, parameterSelectionNs;
        public long coefficientNs, prefixSumNs, densityNs, mergeNs, overheadNs;
        public long visits;
        public int leftDimension, rightDimension;
        public boolean cacheHit;
        public long cacheNs;
        public int occupied, order;
        public double bandwidth, baseBandwidth, radius, beta, lambda, rho;

        public Pair(int index, int startX, int endX) {
            this.index = index;
            this.startX = startX;
            this.endX = endX;
            leftDimension = index; rightDimension = index + 1;
        }

        public long measuredNs() {
            return sum(coordinateMappingNs, rasterizationNs, bandwidthNs, parameterSelectionNs,
                    coefficientNs, prefixSumNs, densityNs, mergeNs, cacheNs);
        }

        public long totalNs() {
            return sum(measuredNs(), overheadNs);
        }

        public Breakdown breakdown() {
            return new Breakdown(sum(coordinateMappingNs, rasterizationNs), coefficientNs, prefixSumNs, densityNs,
                    sum(bandwidthNs, parameterSelectionNs, mergeNs, cacheNs, overheadNs));
        }

        public Map<String, Long> detailNanos() {
            Map<String, Long> result = new LinkedHashMap<>();
            result.put("coordinate_mapping", coordinateMappingNs);
            result.put("interpolation", rasterizationNs);
            result.put("bandwidth", bandwidthNs);
            result.put("parameter_selection", parameterSelectionNs);
            result.put("coefficient_preparation", coefficientNs);
            result.put("prefix_sum", prefixSumNs);
            result.put("density_evaluation", densityNs);
            result.put("merge", mergeNs);
            result.put("cache", cacheNs);
            return result;
        }

        public JSONObject toJson() {
            return new JSONObject().put("axis_pair", index).put("left_dimension", leftDimension).put("right_dimension", rightDimension)
                    .put("start_x", startX).put("end_x", endX).put("local_width", endX - startX + 1)
                    .put("pixel_visits", visits).put("occupied_pixels", occupied).put("bandwidth", bandwidth)
                    .put("base_bandwidth", baseBandwidth).put("cache_hit", cacheHit).put("order", order).put("radius", radius).put("lambda", lambda)
                    .put("beta", Double.isFinite(beta) ? beta : JSONObject.NULL)
                    .put("rho", Double.isFinite(rho) ? rho : JSONObject.NULL)
                    .put("breakdown_ns", new JSONObject(breakdown().toNanos()))
                    .put("stages_ns", new JSONObject(detailNanos())).put("other_pair_ns", overheadNs)
                    .put("accumulated_pair_ns", totalNs());
        }
    }

    public Map<String, Long> stageSums() {
        Map<String, Long> sums = new LinkedHashMap<>();
        for (Pair pair : pairs) {
            for (Map.Entry<String, Long> entry : pair.detailNanos().entrySet()) {
                sums.merge(entry.getKey(), entry.getValue(), Math::addExact);
            }
        }
        return sums;
    }

    public Breakdown axisPairBreakdown() {
        Breakdown result = new Breakdown(0, 0, 0, 0, 0);
        for (Pair pair : pairs) result = result.plus(pair.breakdown());
        return result;
    }

    public long pairSum() {
        long total = 0;
        for (Pair pair : pairs) total = Math.addExact(total, pair.totalNs());
        return total;
    }

    public Map<String, Long> runtimeBreakNanos() {
        if (parallel) throw new IllegalStateException("Additive runtimeBreak totals require single mode");
        Breakdown pairs = axisPairBreakdown();
        long otherNs = endToEndNs - sum(pairs.interpolationNs, pairs.coefficientNs, pairs.prefixSumNs, pairs.densityNs);
        return new Breakdown(pairs.interpolationNs, pairs.coefficientNs, pairs.prefixSumNs, pairs.densityNs, otherNs).toNanos();
    }

    public JSONObject toJson() {
        JSONArray records = new JSONArray();
        for (Pair pair : pairs) records.put(pair.toJson());
        JSONObject globals = new JSONObject().put("input_read", inputReadNs).put("extrema_preprocessing", extremaNs)
                .put("output_matrix_conversion", matrixNs).put("density_output", densityOutputNs)
                .put("outside_calculation", nonnegative(endToEndNs - calculationNs - matrixNs - densityOutputNs))
                .put("calculation_unattributed", parallel ? JSONObject.NULL
                        : nonnegative(calculationNs - inputReadNs - extremaNs - pairSum()));
        return new JSONObject().put("calculation_wall_ns", calculationNs).put("end_to_end_wall_ns", endToEndNs)
                .put("axis_pair_stage_sums_ns", new JSONObject(stageSums()))
                .put("axis_pair_breakdown_sums_ns", new JSONObject(axisPairBreakdown().toNanos()))
                .put("global_stages_ns", globals).put("axis_pairs", records)
                .put("stage_sum_semantics", parallel ? "Accumulated task elapsed time; not additive wall time"
                        : "Sequential axis-pair elapsed times summed by stage")
                .put("runtimeBreak_ns", parallel ? JSONObject.NULL : new JSONObject(runtimeBreakNanos()));
    }

    private static long sum(long... values) {
        long result = 0;
        for (long value : values) result = Math.addExact(result, nonnegative(value));
        return result;
    }

    private static long nonnegative(long value) {
        if (value < 0) throw new IllegalStateException("Inconsistent timing boundaries");
        return value;
    }
}
