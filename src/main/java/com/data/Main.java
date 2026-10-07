package com.data;

import com.data.Do.PixelSet;
import com.data.Do.DirectGaussianReference;
import com.data.Utils.*;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class Main {
    public static void main(String[] args) {
        int status=execute(args,System.out,System.err);
        if(status!=0) System.exit(status);
    }
    public static int execute(String[] args,PrintStream out,PrintStream error) {
        if(args.length==1 && args[0].equals("--help")) {
            out.println("java -jar target/POSE-1.0-SNAPSHOT.jar --input data.csv [--methodId 1|2] [--nrows 768] [--x_res 640] [--y_res 480] [--errorA 0.1] [--weight 1] [--bandwidth auto|positive-number] [--bandwidthScale 1] [--threadMode single|multi] [--threads N] [--timeoutSec 3600] [--outputDir result] [--datasetId 1]");
            out.println("Dimensions: --dims N | --dimAnalysis | --dimSelection 0,2,4 [--axisOrder 4,0,2 | --axisOrders '0,2,4;4,0,2']");
            out.println("--axisOrder and --axisOrders also work without --dimSelection. Indices refer to zero-based input columns. --axisOrders enables an in-process density cache.");
            out.println("--compareScan verifies the full output against a direct Gaussian sum after POSE timing; verification has its own timeout and measurements.");
            out.println("Default: single worker, all named columns, automatic scaled Scott bandwidth. datasetId is an output label. POSE uses absolute errorA; errorR is not a POSE parameter.");
            return 0;
        }
        MainStart runner=null; Path directory=null, summary=null;
        JSONArray results=new JSONArray();
        try {
            RunConfig config=RunConfig.parse(args);
            String inputHash=SaveResult.sha256(config.input);
            List<List<Integer>> views=config.resolveViews(new DataLoader().getAvailableColumns(config.input.toString()));
            Files.createDirectories(config.output);
            if(config.dimAnalysis || config.axisOrders!=null) summary=Files.createTempFile(config.output,"pose-analysis-",".json");
            AxisPairDensityCache cache=config.axisOrders==null?null:new AxisPairDensityCache();
            for(int viewIndex=0;viewIndex<views.size();viewIndex++) {
                directory=null;
                if(!inputHash.equals(SaveResult.sha256(config.input))) throw new IllegalStateException("Input file changed during the run");
                runner=new MainStart(config,views.get(viewIndex),cache,inputHash);
                final MainStart calculation=runner;
                PixelSet pixels=awaitCalculation(calculation::run,config.timeoutSeconds,TimeUnit.SECONDS,calculation::cancel);
                RuntimeBreakdown timing=runner.getTiming();
                directory=Files.createTempDirectory(config.output,"pose-");
                long phase=System.nanoTime();
                double[][] matrix=new RgbImage(config.width,config.height,runner.getXInfo()).transferDenistyToMatrix(pixels);
                timing.matrixNs=System.nanoTime()-phase;
                phase=System.nanoTime(); SaveResult.writeDensity(matrix,directory); timing.densityOutputNs=System.nanoTime()-phase;
                timing.endToEndNs=System.nanoTime()-runner.getStartNs();
                if(!inputHash.equals(SaveResult.sha256(config.input))) throw new IllegalStateException("Input file changed during the run");
                JSONObject validation=null;
                if(config.compareScan) validation=awaitCalculation(
                        ()->DirectGaussianReference.compare(calculation.getDataset(),pixels,timing.pairs,config.weight,config.epsilon),
                        config.timeoutSeconds,TimeUnit.SECONDS,()->{});
                runner.releaseDataset();
                JSONObject report=config.toJson().put("input_sha256",inputHash).put("environment",SaveResult.environment())
                        .put("view_index",viewIndex+1).put("axis_order",runner.getAxisOrder())
                        .put("actual_rows",runner.getActualRows()).put("dimensions",runner.getDimensions())
                        .put("effective_workers",runner.getEffectiveWorkers()).put("observed_compute_threads",runner.getObservedWorkers())
                        .put("cache_enabled",cache!=null).put("cache_entries",cache==null?0:cache.size())
                        .put("validation",validation==null?JSONObject.NULL:validation).put("timing",timing.toJson())
                        .put("calculation_scope","Input loading through final axis-pair merge and worker shutdown, including bandwidth, parameter selection and optional cache work")
                        .put("end_to_end_scope","Calculation plus final matrix conversion and density.json writing; includes intervening orchestration")
                        .put("excluded_scope","JVM startup, argument parsing, analysis/view setup, input header discovery, input checksums, implementation fingerprints, direct Gaussian verification, run.json and CSV writing, analysis summaries, console reporting");
                SaveResult.writeMetadata(report,timing,directory);
                printTiming(out,timing);
                if(validation!=null) out.println("Direct Gaussian maximum absolute error: "+validation.getDouble("maximum_absolute_error"));
                out.println("Output: "+directory);
                results.put(new JSONObject().put("view_index",viewIndex+1).put("axis_order",runner.getAxisOrder())
                        .put("dimensions",runner.getDimensions()).put("actual_rows",runner.getActualRows())
                        .put("output_directory",directory.getFileName().toString()).put("status","completed")
                        .put("calculation_wall_ns",timing.calculationNs).put("end_to_end_wall_ns",timing.endToEndNs)
                        .put("cache_hits",timing.pairs.stream().filter(pair->pair.cacheHit).count())
                        .put("runtimeBreak_ns",timing.parallel?JSONObject.NULL:new JSONObject(timing.runtimeBreakNanos())));
                if(summary!=null) writeSummary(summary,results,"running",null);
                runner.cancel(); runner=null;
            }
            if(summary!=null) { writeSummary(summary,results,"completed",null); out.println("Analysis summary: "+summary); }
            return 0;
        } catch(Exception exception) {
            Throwable cause=exception;
            while(cause instanceof ExecutionException && cause.getCause()!=null) cause=cause.getCause();
            if(cause instanceof InterruptedException) Thread.currentThread().interrupt();
            error.println("POSE failed: "+cause.getClass().getSimpleName()+": "+cause.getMessage());
            if(directory!=null) {
                try { Files.write(directory.resolve("run.json"),new JSONObject().put("status","failed").put("error",cause.toString()).toString(2).getBytes(StandardCharsets.UTF_8)); }
                catch(Exception secondary) { error.println("Could not write failure record: "+secondary.getMessage()); }
            }
            if(summary!=null) {
                try { writeSummary(summary,results,"failed",cause.toString()); }
                catch(Exception secondary) { error.println("Could not write analysis summary: "+secondary.getMessage()); }
            }
            return cause instanceof TimeoutException?124:1;
        } finally { if(runner!=null) runner.cancel(); }
    }
    private static void printTiming(PrintStream out,RuntimeBreakdown timing) {
        out.println("Calculation wall seconds: "+timing.calculationNs/1e9);
        out.println("End-to-end wall seconds: "+timing.endToEndNs/1e9);
        out.println(timing.parallel?"Axis-pair task time breakdown (seconds; not wall time):":"Running time breakdown (seconds):");
        Map<String,Long> breakdown=timing.parallel?timing.axisPairBreakdown().toNanos():timing.runtimeBreakNanos();
        for(Map.Entry<String,Long> entry:breakdown.entrySet()) out.println(entry.getKey()+" = "+entry.getValue()/1e9);
        if(!timing.parallel) out.println("Total = "+timing.endToEndNs/1e9);
    }
    private static void writeSummary(Path path,JSONArray runs,String status,String error) throws Exception {
        JSONObject record=new JSONObject().put("implementation","POSE").put("status",status).put("runs",runs);
        if(error!=null) record.put("error",error);
        SaveResult.writeJson(record,path);
        StringBuilder csv=new StringBuilder("view,dimensions,actual_rows,axis_order,calculation_seconds,end_to_end_seconds,cache_hits");
        for(String component:RuntimeBreakdown.COMPONENTS) csv.append(',').append(component);
        csv.append('\n');
        for(int i=0;i<runs.length();i++) {
            JSONObject run=runs.getJSONObject(i);
            csv.append(run.getInt("view_index")).append(',').append(run.getInt("dimensions")).append(',').append(run.getInt("actual_rows"))
                    .append(',').append('"').append(run.getJSONArray("axis_order").toString()).append('"')
                    .append(',').append(run.getLong("calculation_wall_ns")/1e9).append(',').append(run.getLong("end_to_end_wall_ns")/1e9)
                    .append(',').append(run.getLong("cache_hits"));
            for(String component:RuntimeBreakdown.COMPONENTS) {
                csv.append(',');
                if(!run.isNull("runtimeBreak_ns")) csv.append(run.getJSONObject("runtimeBreak_ns").getLong(component)/1e9);
            }
            csv.append('\n');
        }
        String name=path.getFileName().toString();
        Files.write(path.resolveSibling(name.substring(0,name.length()-5)+".csv"),csv.toString().getBytes(StandardCharsets.UTF_8));
    }
    static <T> T awaitCalculation(Callable<T> calculation,long timeout,TimeUnit unit,Runnable cancel) throws Exception {
        ExecutorService coordinator=Executors.newSingleThreadExecutor(runnable->{ Thread thread=new Thread(runnable,"POSE-calculation"); thread.setDaemon(true); return thread; });
        Future<T> future=coordinator.submit(calculation);
        try { return future.get(timeout,unit); }
        finally {
            if(!future.isDone()) { cancel.run(); future.cancel(true); }
            coordinator.shutdownNow();
            if(!Thread.currentThread().isInterrupted()) coordinator.awaitTermination(5,TimeUnit.SECONDS);
        }
    }
}
