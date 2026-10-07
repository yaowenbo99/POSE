package com.data.Utils;

import com.data.Do.PixelSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class AxisPairDensityCache {
    private final ConcurrentMap<String, Entry> entries = new ConcurrentHashMap<>();

    public Entry get(String key) { return entries.get(key); }
    public void put(String key, PixelSet density, RuntimeBreakdown.Pair pair) {
        entries.put(key, new Entry(density.copy(), pair));
    }
    public int size() { return entries.size(); }

    public static final class Entry {
        private final PixelSet density;
        private final long visits;
        private final int occupied, order;
        private final double bandwidth, baseBandwidth, radius, beta, lambda, rho;
        private Entry(PixelSet density, RuntimeBreakdown.Pair pair) {
            this.density = density;
            visits = pair.visits; occupied = pair.occupied; order = pair.order;
            bandwidth = pair.bandwidth; baseBandwidth = pair.baseBandwidth;
            radius = pair.radius; beta = pair.beta; lambda = pair.lambda; rho = pair.rho;
        }
        public PixelSet restore(RuntimeBreakdown.Pair pair) {
            pair.visits = visits; pair.occupied = occupied; pair.order = order;
            pair.bandwidth = bandwidth; pair.baseBandwidth = baseBandwidth;
            pair.radius = radius; pair.beta = beta; pair.lambda = lambda; pair.rho = rho;
            pair.cacheHit = true;
            return density.copy();
        }
    }
}
