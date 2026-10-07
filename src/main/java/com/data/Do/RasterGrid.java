package com.data.Do;
import com.data.Utils.Cancellation;
public final class RasterGrid {
    private final int width, height;
    private final long[] counts;
    private long mass;
    private int occupied;
    public RasterGrid(int width, int height) {
        if (width < 1 || height < 1) throw new IllegalArgumentException("Positive grid dimensions required");
        this.width = width; this.height = height;
        counts = new long[Math.multiplyExact(width, height)];
    }
    public void visit(int x, int y) { add(x, y, 1); }
    public void add(int x, int y, long amount) {
        if (x < 0 || x >= width || y < 0 || y >= height || amount < 0) throw new IllegalArgumentException("Invalid pixel or multiplicity");
        int index = x * height + y;
        long nextMass = Math.addExact(mass, amount), nextCount = Math.addExact(counts[index], amount);
        if (counts[index] == 0 && amount > 0) occupied++;
        counts[index] = nextCount; mass = nextMass;
    }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public long getMass() { return mass; }
    public int getOccupied() { return occupied; }
    public long getCount(int x, int y) { return counts[x * height + y]; }
    public double[][] getCounts() {
        double[][] result = new double[width][height];
        for (int x = 0; x < width; x++) {
            Cancellation.check();
            for (int y = 0; y < height; y++) result[x][y] = getCount(x, y);
        }
        return result;
    }
    public double scottBandwidth() {
        if (mass <= 1) return 1.0;
        double sumX = 0, sumY = 0;
        for (int x = 0; x < width; x++) {
            Cancellation.check();
            for (int y = 0; y < height; y++) {
                double count = getCount(x, y); sumX += count*x; sumY += count*y;
            }
        }
        double meanX = sumX/mass, meanY = sumY/mass, varX = 0, varY = 0;
        for (int x = 0; x < width; x++) {
            Cancellation.check();
            for (int y = 0; y < height; y++) {
                double count = getCount(x, y);
                varX += count*(x-meanX)*(x-meanX); varY += count*(y-meanY)*(y-meanY);
            }
        }
        double sigma = (Math.sqrt(varX/(mass-1.0))+Math.sqrt(varY/(mass-1.0)))/2.0;
        return Math.max(1.0, 0.6*Math.pow(mass, -1.0/6.0)*sigma);
    }
}
