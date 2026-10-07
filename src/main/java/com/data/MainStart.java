package com.data;
import com.data.Do.*;
import com.data.Utils.*;
import java.util.*;
import java.security.MessageDigest;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
public final class MainStart {
    private final RunConfig config;
    private final RuntimeBreakdown timing;
    private final Set<String> workerNames=ConcurrentHashMap.newKeySet();
    private volatile ExecutorService workers;
    private volatile boolean cancelled;
    private long startNs;
    private int actualRows, dimensions, effectiveWorkers;
    private final Set<Integer> xInfo=new HashSet<>();
    private List<Integer> axisOrder;
    private final AxisPairDensityCache cache;
    private final String inputHash;
    private double[][] dataset;
    public MainStart(RunConfig config) { this(config, null, null, ""); }
    public MainStart(RunConfig config, List<Integer> order, AxisPairDensityCache cache, String inputHash) {
        this.config=config; this.axisOrder=order==null?null:new ArrayList<>(order);
        this.cache=cache; this.inputHash=inputHash; timing=new RuntimeBreakdown(config.parallel);
    }
    public PixelSet run() throws Exception {
        startNs=System.nanoTime();
        try {
            long phase=System.nanoTime();
            DataLoader loader=new DataLoader();
            if(axisOrder==null) axisOrder=config.resolveViews(loader.getAvailableColumns(config.input.toString())).get(0);
            dataset=loader.loadDataByIndices(config.input.toString(),config.rows,axisOrder);
            timing.inputReadNs=System.nanoTime()-phase;
            phase=System.nanoTime();
            DataHandler handler=new DataHandler(dataset,config.width,config.height);
            timing.extremaNs=System.nanoTime()-phase;
            actualRows=dataset.length; dimensions=dataset[0].length;
            effectiveWorkers=config.parallel?Math.min(config.requestedThreads,dimensions-1):1;
            PixelSet output=new PixelSet(config.width,config.height);
            if(config.parallel) workers=Executors.newFixedThreadPool(effectiveWorkers, runnable -> {
                Thread thread=new Thread(runnable,"POSE-axis-worker"); thread.setDaemon(true); return thread;
            });
            for(int batch=0;batch<dimensions-1;batch+=effectiveWorkers) {
                check();
                if(!config.parallel) {
                    merge(output,computePair(batch,handler));
                } else {
                    List<Future<PairResult>> futures=new ArrayList<>();
                    int limit=Math.min(dimensions-1,batch+effectiveWorkers);
                    for(int j=batch;j<limit;j++) { final int index=j; futures.add(workers.submit(() -> computePair(index,handler))); }
                    for(Future<PairResult> future:futures) merge(output,future.get());
                }
            }
            return output;
        } finally {
            if(workers!=null) {
                workers.shutdownNow();
                if(!Thread.currentThread().isInterrupted()) workers.awaitTermination(5,TimeUnit.SECONDS);
            }
            timing.calculationNs=System.nanoTime()-startNs;
        }
    }
    private PairResult computePair(int index,DataHandler handler) {
        check(); workerNames.add(Long.toString(Thread.currentThread().getId()));
        long pairStart=System.nanoTime();
        int start=(int)((long)(config.width-1)*index/(dimensions-1));
        int end=(int)((long)(config.width-1)*(index+1)/(dimensions-1));
        int width=end-start+1;
        RuntimeBreakdown.Pair record=new RuntimeBreakdown.Pair(index,start,end);
        record.leftDimension=axisOrder.get(index); record.rightDimension=axisOrder.get(index+1);
        String key=null;
        if(cache!=null) {
            long cacheStart=System.nanoTime();
            key=cacheKey(index,width);
            AxisPairDensityCache.Entry cached=cache.get(key);
            if(cached!=null) {
                PixelSet density=cached.restore(record);
                record.cacheNs=System.nanoTime()-cacheStart;
                record.overheadNs=System.nanoTime()-pairStart-record.measuredNs();
                return new PairResult(record,density);
            }
            record.cacheNs=System.nanoTime()-cacheStart;
        }
        long phase=System.nanoTime();
        int[] leftY=new int[actualRows],rightY=new int[actualRows];
        for(int i=0;i<actualRows;i++) { check(); leftY[i]=handler.mapY(i,index); rightY[i]=handler.mapY(i,index+1); }
        record.coordinateMappingNs=System.nanoTime()-phase;
        phase=System.nanoTime();
        RasterGrid grid=new RasterGrid(width,config.height);
        for(int i=0;i<actualRows;i++) { check(); Interpolation.bresenhamLine(0,leftY[i],width-1,rightY[i],grid::visit); }
        record.rasterizationNs=System.nanoTime()-phase;
        record.visits=grid.getMass(); record.occupied=grid.getOccupied();
        phase=System.nanoTime();
        double baseBandwidth=config.fixedBandwidth==null?grid.scottBandwidth():config.fixedBandwidth;
        double bandwidth=baseBandwidth*config.bandwidthScale;
        if(!Double.isFinite(bandwidth)||bandwidth<=0) throw new ArithmeticException("Invalid scaled bandwidth");
        record.baseBandwidth=baseBandwidth;
        record.bandwidth=bandwidth; record.bandwidthNs=System.nanoTime()-phase;
        phase=System.nanoTime();
        OrderParams parameters=new OrderParams(config.methodId,bandwidth,config.weight,config.epsilon);
        record.parameterSelectionNs=System.nanoTime()-phase;
        record.order=parameters.getU(); record.radius=parameters.getRC(); record.lambda=parameters.getBestLambda();
        record.rho=parameters.getRho(); record.beta=config.methodId==2?OrderParams.computeChebyshevBeta(record.radius,bandwidth):Double.NaN;
        Pose pose=new Pose(config.methodId,parameters,width,config.height,grid,bandwidth);
        phase=System.nanoTime(); pose.prepareCoefficients(parameters); record.coefficientNs=System.nanoTime()-phase;
        phase=System.nanoTime(); pose.buildPrefixSum(); record.prefixSumNs=System.nanoTime()-phase;
        phase=System.nanoTime();
        PixelSet density=new PixelSet(width,config.height);
        pose.evaluateDensity(density,0,width-1,parameters);
        record.densityNs=System.nanoTime()-phase;
        if(cache!=null) {
            phase=System.nanoTime(); cache.put(key,density,record); record.cacheNs+=System.nanoTime()-phase;
        }
        long measured=record.measuredNs();
        record.overheadNs=System.nanoTime()-pairStart-measured;
        return new PairResult(record,density);
    }
    private void merge(PixelSet output,PairResult pair) {
        long phase=System.nanoTime();
        for(int x=0;x<pair.density.getX_res();x++) {
            check();
            for(int y=0;y<config.height;y++) output.addDensity(pair.record.startX+x,y,pair.density.getPixels()[x][y]);
        }
        xInfo.add(pair.record.startX); xInfo.add(pair.record.endX);
        pair.record.mergeNs=System.nanoTime()-phase;
        timing.pairs.add(pair.record);
    }
    private String cacheKey(int index,int width) {
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            String parameters=inputHash+":"+axisOrder.get(index)+":"+axisOrder.get(index+1)+":"+width+":"+config.height
                    +":"+config.methodId+":"+Double.toHexString(config.epsilon)+":"+Double.toHexString(config.weight)
                    +":"+config.fixedBandwidth+":"+Double.toHexString(config.bandwidthScale)+":"+actualRows;
            digest.update(parameters.getBytes(StandardCharsets.UTF_8));
            ByteBuffer values=ByteBuffer.allocate(16);
            for(double[] row:dataset) {
                check(); values.clear(); values.putDouble(row[index]); values.putDouble(row[index+1]); digest.update(values.array());
            }
            return Base64.getEncoder().encodeToString(digest.digest());
        } catch(java.security.NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
    }
    public List<Integer> getAxisOrder() { return Collections.unmodifiableList(axisOrder); }
    public double[][] getDataset() { return dataset; }
    public void releaseDataset() { dataset=null; }
    public void cancel() { cancelled=true; ExecutorService pool=workers; if(pool!=null) pool.shutdownNow(); }
    private void check() { Cancellation.check(); if(cancelled) throw new CancellationException("Calculation cancelled"); }
    public RuntimeBreakdown getTiming() { return timing; }
    public Set<Integer> getXInfo() { return xInfo; }
    public long getStartNs() { return startNs; }
    public int getActualRows() { return actualRows; }
    public int getDimensions() { return dimensions; }
    public int getEffectiveWorkers() { return effectiveWorkers; }
    public int getObservedWorkers() { return workerNames.size(); }
    private static final class PairResult {
        final RuntimeBreakdown.Pair record;
        final PixelSet density;
        PairResult(RuntimeBreakdown.Pair record,PixelSet density) { this.record=record; this.density=density; }
    }
}
