package com.data;

import org.json.JSONObject;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

public final class RunConfig {
    public final Path input, output;
    public final int methodId, datasetId, rows, width, height, requestedThreads;
    public final long timeoutSeconds;
    public final boolean parallel, dimAnalysis, compareScan;
    public final Double fixedBandwidth;
    public final double epsilon, weight, bandwidthScale;
    public final Integer dims;
    public final List<Integer> dimSelection, axisOrder;
    public final List<List<Integer>> axisOrders;

    private RunConfig(Map<String,String> args) {
        if (!args.containsKey("--input")) throw new IllegalArgumentException("--input CSV-or-XLSX-path is required");
        input = Paths.get(args.get("--input")).toAbsolutePath().normalize();
        output = Paths.get(args.getOrDefault("--outputDir", "result")).toAbsolutePath().normalize();
        methodId = Integer.parseInt(args.getOrDefault("--methodId", "2"));
        datasetId = Integer.parseInt(args.getOrDefault("--datasetId", "1"));
        rows = Integer.parseInt(args.getOrDefault("--nrows", "768"));
        width = Integer.parseInt(args.getOrDefault("--x_res", "640"));
        height = Integer.parseInt(args.getOrDefault("--y_res", "480"));
        epsilon = Double.parseDouble(args.getOrDefault("--errorA", "0.1"));
        weight = Double.parseDouble(args.getOrDefault("--weight", "1.0"));
        bandwidthScale = Double.parseDouble(args.getOrDefault("--bandwidthScale", "1.0"));
        timeoutSeconds = Long.parseLong(args.getOrDefault("--timeoutSec", "3600"));
        String mode = args.getOrDefault("--threadMode", "single");
        if (!mode.equals("single") && !mode.equals("multi")) throw new IllegalArgumentException("--threadMode must be single or multi");
        parallel = mode.equals("multi");
        requestedThreads = Integer.parseInt(args.getOrDefault("--threads", Integer.toString(parallel ? Runtime.getRuntime().availableProcessors() : 1)));
        String bandwidth = args.getOrDefault("--bandwidth", "auto");
        fixedBandwidth = bandwidth.equals("auto") ? null : Double.valueOf(bandwidth);
        dims = args.containsKey("--dims") ? Integer.valueOf(args.get("--dims")) : null;
        dimSelection = indices(args.get("--dimSelection"), "--dimSelection");
        axisOrder = indices(args.get("--axisOrder"), "--axisOrder");
        List<List<Integer>> orders = null;
        if (args.containsKey("--axisOrders")) {
            orders = new ArrayList<>();
            for (String order : args.get("--axisOrders").split(";", -1)) orders.add(indices(order, "--axisOrders"));
        }
        axisOrders = orders == null ? null : Collections.unmodifiableList(orders);
        dimAnalysis = args.containsKey("--dimAnalysis");
        compareScan = args.containsKey("--compareScan");
        if (methodId != 1 && methodId != 2) throw new IllegalArgumentException("--methodId must be 1 or 2");
        if (rows < 1 || width < 1 || height < 1 || requestedThreads < 1 || timeoutSeconds < 1) throw new IllegalArgumentException("Rows, resolution, workers and timeout must be positive");
        if (!parallel && requestedThreads != 1) throw new IllegalArgumentException("Single mode requires --threads 1");
        if (!positive(epsilon) || !positive(weight) || !positive(bandwidthScale) || (fixedBandwidth != null && !positive(fixedBandwidth))) throw new IllegalArgumentException("Error, weight, bandwidth scale and fixed bandwidth must be finite and positive");
        if (fixedBandwidth != null && !positive(fixedBandwidth * bandwidthScale)) throw new IllegalArgumentException("Scaled bandwidth must be finite and positive");
        if (dims != null && dims < 2) throw new IllegalArgumentException("--dims must be at least 2");
        boolean explicit = dimSelection != null || axisOrder != null || axisOrders != null;
        if (dims != null && explicit) throw new IllegalArgumentException("--dims conflicts with explicit dimension selection or ordering");
        if (dimAnalysis && (dims != null || explicit)) throw new IllegalArgumentException("--dimAnalysis cannot be combined with dimension selection or ordering");
        if (axisOrder != null && axisOrders != null) throw new IllegalArgumentException("--axisOrder conflicts with --axisOrders");
        if (dimSelection != null) {
            if (axisOrder != null) sameSet(dimSelection, axisOrder);
            if (axisOrders != null) for (List<Integer> order : axisOrders) sameSet(dimSelection, order);
        }
        Math.multiplyExact(width, height);
    }

    public static RunConfig parse(String[] args) {
        Set<String> flags = new HashSet<>(Arrays.asList("--dimAnalysis", "--compareScan"));
        Set<String> known = new HashSet<>(Arrays.asList("--input", "--outputDir", "--methodId", "--datasetId", "--nrows", "--x_res", "--y_res", "--errorA", "--weight", "--timeoutSec", "--threadMode", "--threads", "--bandwidth", "--bandwidthScale", "--dims", "--dimSelection", "--axisOrder", "--axisOrders"));
        Map<String,String> values = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String key = args[i], value;
            if (flags.contains(key)) value = "true";
            else {
                if (!known.contains(key) || i + 1 >= args.length || args[i + 1].startsWith("--")) throw new IllegalArgumentException("Unknown argument or missing value: " + key);
                value = args[++i];
            }
            if (values.put(key, value) != null) throw new IllegalArgumentException("Duplicate argument: " + key);
        }
        return new RunConfig(values);
    }

    public List<List<Integer>> resolveViews(List<Integer> available) {
        if (available.size() < 2) throw new IllegalArgumentException("Input requires at least two named columns");
        List<List<Integer>> views = new ArrayList<>();
        if (dimAnalysis) {
            for (int count = 2; count <= available.size(); count++) views.add(new ArrayList<>(available.subList(0, count)));
        } else if (axisOrders != null) views.addAll(axisOrders);
        else if (axisOrder != null) views.add(axisOrder);
        else if (dimSelection != null) views.add(dimSelection);
        else {
            int count = dims == null ? available.size() : dims;
            if (count > available.size()) throw new IllegalArgumentException("--dims exceeds the available dimensions");
            views.add(new ArrayList<>(available.subList(0, count)));
        }
        for (List<Integer> view : views) if (!available.containsAll(view)) throw new IllegalArgumentException("Dimension index outside the named input columns: " + view);
        return views;
    }

    public JSONObject toJson() {
        return new JSONObject().put("implementation", "POSE").put("method_id", methodId).put("dataset_id", datasetId)
                .put("input_name", input.getFileName().toString()).put("requested_rows", rows).put("canvas_width", width).put("canvas_height", height)
                .put("epsilon", epsilon).put("weight", weight).put("interpolation", "Bresenham")
                .put("bandwidth_mode", fixedBandwidth == null ? "auto_scott_scaled" : "fixed")
                .put("fixed_bandwidth", fixedBandwidth == null ? JSONObject.NULL : fixedBandwidth).put("bandwidth_scale", bandwidthScale)
                .put("scott_scale", fixedBandwidth == null ? 0.6 : JSONObject.NULL).put("scott_minimum", fixedBandwidth == null ? 1.0 : JSONObject.NULL)
                .put("thread_mode", parallel ? "multi" : "single").put("requested_workers", requestedThreads)
                .put("calculation_timeout_seconds", timeoutSeconds).put("requested_dimensions", dims == null ? JSONObject.NULL : dims)
                .put("dimension_selection", dimSelection == null ? JSONObject.NULL : dimSelection)
                .put("requested_axis_order", axisOrder == null ? JSONObject.NULL : axisOrder)
                .put("requested_axis_orders", axisOrders == null ? JSONObject.NULL : axisOrders)
                .put("dimensionality_analysis", dimAnalysis).put("compare_scan", compareScan);
    }

    private static List<Integer> indices(String raw, String flag) {
        if (raw == null) return null;
        List<Integer> result = new ArrayList<>();
        for (String token : raw.split(",", -1)) {
            int index;
            try { index = Integer.parseInt(token.trim()); }
            catch (NumberFormatException e) { throw new IllegalArgumentException(flag + " requires comma-separated integer indices", e); }
            if (index < 0 || result.contains(index)) throw new IllegalArgumentException(flag + " requires unique nonnegative indices");
            result.add(index);
        }
        if (result.size() < 2) throw new IllegalArgumentException(flag + " requires at least two indices");
        return Collections.unmodifiableList(result);
    }
    private static void sameSet(List<Integer> selection, List<Integer> order) {
        if (selection.size() != order.size() || !new HashSet<>(selection).equals(new HashSet<>(order))) throw new IllegalArgumentException("Axis order must contain exactly the selected dimensions");
    }
    private static boolean positive(double value) { return Double.isFinite(value) && value > 0; }
}
