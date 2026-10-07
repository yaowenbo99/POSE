package com.data.Do;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import com.data.Utils.Cancellation;

public class Pose {
    int methodId;
    OrderParams params;
    int xRes;
    int yRes;
    RasterGrid grid;
    double bandwidthForPair;

    private int maxPow;
    private int rcPix;
    private long pjSize;
    private double[][] binomial;
    private BigDecimal[] aTaylor;
    private ChebCoefficients chebyshev;
    private double[][] prefixSums;
    private boolean coefficientsPrepared;
    private boolean prefixSumBuilt;

    private static final MathContext MC = new MathContext(200, RoundingMode.HALF_UP);

    public Pose(int methodId, OrderParams params, int xRes, int yRes, RasterGrid grid, double bandwidthForPair) {
        this.methodId = methodId;
        this.params = params;
        this.xRes = xRes;
        this.yRes = yRes;
        this.grid = grid;
        this.bandwidthForPair = bandwidthForPair;
    }

    public void run(PixelSet localSet, int startX, int endX, OrderParams params) {
        if (!hasPixels()) {
            return;
        }
        prepareCoefficients(params);
        buildPrefixSum();
        evaluateDensity(localSet, startX, endX, params);
    }

    public boolean hasPixels() {
        return grid != null && grid.getMass() > 0;
    }

    public void prepareCoefficients(OrderParams params) {
        if (!hasPixels()) {
            return;
        }

        final int u = params.getU();
        this.maxPow = Math.multiplyExact(2, u);
        this.rcPix = (int) Math.floor(params.getRC() + 1e-12);
        this.binomial = computeBinomialCoefficients(u);
        this.aTaylor = null;
        this.chebyshev = null;

        if (methodId == 1) {
            this.aTaylor = prepareTaylorCoefficientsBD(u, bandwidthForPair);
        } else if (methodId == 2) {
            this.chebyshev = prepareChebyshevCoefficients(u, params.getRC(), bandwidthForPair);
        } else {
            throw new IllegalArgumentException("Unknown methodId: " + methodId);
        }

        this.pjSize = grid.getMass();
        this.coefficientsPrepared = true;
        this.prefixSumBuilt = false;
    }

    public void buildPrefixSum() {
        if (!hasPixels()) {
            return;
        }
        ensureCoefficientsPrepared();

        this.prefixSums = buildPrefixSumSetFull(grid, xRes, yRes, maxPow);
        this.prefixSumBuilt = true;
    }

    public void evaluateDensity(PixelSet localSet, int startX, int endX, OrderParams params) {
        if (!hasPixels()) {
            return;
        }
        ensurePrefixSumBuilt();

        int left = Math.max(0, startX);
        int right = Math.min(endX, xRes - 1);

        for (int qx = left; qx <= right; qx++) {
            Cancellation.check();
            double[] qxPow = powTable(qx, maxPow);

            for (int qy = 0; qy < yRes; qy++) {
                Cancellation.check();
                double density;
                if (methodId == 1) {
                    density = evaluateTaylorAtQBig(
                            prefixSums, binomial, aTaylor,
                            qx, qy, rcPix, xRes, yRes, params.getWeight(), pjSize
                    );
                } else {
                    double[] qyPow = powTable(qy, maxPow);
                    density = evaluateChebyshevAtQ(
                            prefixSums, binomial, chebyshev.alpha, chebyshev.expMinusBeta,
                            qxPow, qyPow, qx, qy, rcPix, xRes, yRes,
                            params.getWeight(), pjSize
                    );
                }

                if (!Double.isFinite(density)) throw new ArithmeticException("Nonfinite density at " + qx + "," + qy);
                if (density > 0.0) {
                    localSet.addDensity(qx, qy, density);
                }
            }
        }
    }

    private void ensureCoefficientsPrepared() {
        if (!coefficientsPrepared) {
            throw new IllegalStateException("Coefficients must be prepared before this phase.");
        }
    }

    private void ensurePrefixSumBuilt() {
        ensureCoefficientsPrepared();
        if (!prefixSumBuilt) {
            throw new IllegalStateException("Prefix sums must be built before density evaluation.");
        }
    }

    private BigDecimal[] prepareTaylorCoefficientsBD(int u, double h) {
        BigDecimal[] a = new BigDecimal[u + 1];
        BigDecimal twoH2 = bd(2.0 * h * h);

        a[0] = BigDecimal.ONE;
        for (int k = 1; k <= u; k++) {
            BigDecimal denom = twoH2.multiply(bd(k), MC);
            a[k] = a[k - 1].negate().divide(denom, MC);
        }
        return a;
    }

    private static class ChebCoefficients {
        final double[] alpha;
        final double expMinusBeta;
        final double beta;

        ChebCoefficients(double[] alpha, double expMinusBeta, double beta) {
            this.alpha = alpha;
            this.expMinusBeta = expMinusBeta;
            this.beta = beta;
        }
    }

    private ChebCoefficients prepareChebyshevCoefficients(int u, double rC, double h) {
        double beta = OrderParams.computeChebyshevBeta(rC, h);
        double expMinusBeta = Math.exp(-beta);

        double[] b = chebyshevCoefficientsExp(u, beta);
        double[][] c = chebyshevPowerCoefficients(u);
        double[][] binom = computeBinomialCoefficients(u);

        double[] alpha = new double[u + 1];
        double[] invRcPow2t = new double[u + 1];
        invRcPow2t[0] = 1.0;
        double rc2 = rC * rC;
        for (int t = 1; t <= u; t++) {
            invRcPow2t[t] = invRcPow2t[t - 1] / rc2;
        }

        double[] power = new double[u + 1];
        for (int v = 0; v <= u; v++) {
            Cancellation.check();
            for (int k = v; k <= u; k++) power[v] += b[k] * c[k][v];
        }
        for (int t = 0; t <= u; t++) {
            double sum = 0.0;
            for (int v = t; v <= u; v++) {
                double sign = ((v - t) & 1) == 0 ? 1.0 : -1.0;
                sum += power[v] * binom[v][t] * sign;
            }
            alpha[t] = sum * invRcPow2t[t];
        }

        return new ChebCoefficients(alpha, expMinusBeta, beta);
    }

    private double[] chebyshevCoefficientsExp(int u, double beta) {
        int n = Math.max(200, 20 * (u + 1));
        double[] b = new double[u + 1];

        for (int j = 1; j <= n; j++) {
            Cancellation.check();
            double theta = (j - 0.5) * Math.PI / n;
            double x = Math.cos(theta);
            double fx = Math.exp(-beta * x);

            b[0] += fx;
            for (int k = 1; k <= u; k++) {
                b[k] += fx * Math.cos(k * theta);
            }
        }

        b[0] = b[0] / n;
        for (int k = 1; k <= u; k++) {
            b[k] = 2.0 * b[k] / n;
        }
        return b;
    }

    private double[][] chebyshevPowerCoefficients(int u) {
        double[][] c = new double[u + 1][u + 1];
        c[0][0] = 1.0;

        if (u >= 1) {
            c[1][1] = 1.0;
        }

        for (int k = 1; k <= u - 1; k++) {
            for (int v = 0; v <= k + 1; v++) {
                double left = (v - 1 >= 0) ? c[k][v - 1] : 0.0;
                double right = (v <= k - 1) ? c[k - 1][v] : 0.0;
                c[k + 1][v] = 2.0 * left - right;
            }
        }

        return c;
    }

    private double[][] buildPrefixSumSetFull(RasterGrid grid, int X, int Y, int maxPow) {
        int stride = Math.addExact(Y, 1);
        int size = Math.multiplyExact(Math.addExact(X, 1), stride);
        int dim = Math.addExact(maxPow, 1);
        double[][] S = new double[Math.multiplyExact(dim, dim)][size];
        for (int x = 0; x < X; x++) {
            Cancellation.check();
            double[] pxPow = powTable(x, maxPow);
            for (int y = 0; y < Y; y++) {
                long count = grid.getCount(x, y);
                if (count == 0) continue;
                double[] pyPow = powTable(y, maxPow);
                int baseIdx = (x + 1) * stride + y + 1;
                for (int a = 0; a <= maxPow; a++) {
                    for (int b = 0; b <= maxPow; b++) {
                        S[a * dim + b][baseIdx] = count * pxPow[a] * pyPow[b];
                    }
                }
            }
        }

        for (int ab = 0; ab < S.length; ab++) {
            double[] arr = S[ab];

            for (int x = 1; x <= X; x++) {
                Cancellation.check();
                int rowOff = x * stride;
                int rowOffPrev = (x - 1) * stride;

                for (int y = 1; y <= Y; y++) {
                    int idx = rowOff + y;
                    arr[idx] = arr[idx]
                            + arr[rowOffPrev + y]
                            + arr[rowOff + (y - 1)]
                            - arr[rowOffPrev + (y - 1)];
                }
            }
        }

        return S;
    }

    private double evaluateChebyshevAtQ(double[][] S, double[][] C, double[] alpha, double expMinusBeta,
                                        double[] qxPow, double[] qyPow,
                                        int qx, int qy, int rcPix, int X, int Y,
                                        double w, long pjSize) {
        int u = alpha.length - 1;
        double sum = 0.0;

        for (int t = 0; t <= u; t++) {
            double distSum = distPowSum(S, C, qxPow, qyPow, qx, qy, rcPix, X, Y, t);
            sum += alpha[t] * distSum;
        }

        return (w * expMinusBeta / (double) pjSize) * sum;
    }

    private double evaluateTaylorAtQBig(double[][] S, double[][] C, BigDecimal[] aTaylor,
                                        int qx, int qy, int rcPix, int X, int Y,
                                        double w, long pjSize) {
        int u = aTaylor.length - 1;
        int maxPow = 2 * u;
        BigDecimal[] qxPow = powTableBD(qx, maxPow);
        BigDecimal[] qyPow = powTableBD(qy, maxPow);

        BigDecimal sum = BigDecimal.ZERO;
        for (int k = 0; k <= u; k++) {
            BigDecimal distSum = distPowSumBD(S, C, qxPow, qyPow, qx, qy, rcPix, X, Y, k);
            sum = sum.add(aTaylor[k].multiply(distSum, MC), MC);
        }

        BigDecimal norm = bd(w).divide(BigDecimal.valueOf(pjSize), MC);
        return norm.multiply(sum, MC).doubleValue();
    }

    private double distPowSum(double[][] S, double[][] C,
                              double[] qxPow, double[] qyPow,
                              int qx, int qy, int rcPix, int X, int Y, int k) {
        double total = 0.0;

        for (int i = 0; i <= k; i++) {
            double Cki = C[k][i];
            int twoI = 2 * i;
            int twoKMinusI = 2 * (k - i);

            for (int a = 0; a <= twoI; a++) {
                double C2ia = C[twoI][a];
                double qxTerm = qxPow[twoI - a];

                for (int b = 0; b <= twoKMinusI; b++) {
                    double C2kb = C[twoKMinusI][b];
                    double qyTerm = qyPow[twoKMinusI - b];
                    double sign = (((a + b) & 1) == 0) ? 1.0 : -1.0;
                    double pab = rectSumMonomial(S, a, b, qx, qy, rcPix, X, Y);
                    total += Cki * C2ia * C2kb * qxTerm * qyTerm * sign * pab;
                }
            }
        }

        return total;
    }

    private BigDecimal distPowSumBD(double[][] S, double[][] C,
                                    BigDecimal[] qxPow, BigDecimal[] qyPow,
                                    int qx, int qy, int rcPix, int X, int Y, int k) {
        BigDecimal total = BigDecimal.ZERO;

        for (int i = 0; i <= k; i++) {
            BigDecimal Cki = bd(C[k][i]);
            int twoI = 2 * i;
            int twoKMinusI = 2 * (k - i);

            for (int a = 0; a <= twoI; a++) {
                BigDecimal C2ia = bd(C[twoI][a]);
                BigDecimal qxTerm = qxPow[twoI - a];

                for (int b = 0; b <= twoKMinusI; b++) {
                    BigDecimal C2kb = bd(C[twoKMinusI][b]);
                    BigDecimal qyTerm = qyPow[twoKMinusI - b];
                    BigDecimal sign = (((a + b) & 1) == 0) ? BigDecimal.ONE : BigDecimal.ONE.negate();
                    double pabD = rectSumMonomial(S, a, b, qx, qy, rcPix, X, Y);
                    if (pabD == 0.0) {
                        continue;
                    }

                    BigDecimal term = Cki
                            .multiply(C2ia, MC)
                            .multiply(C2kb, MC)
                            .multiply(qxTerm, MC)
                            .multiply(qyTerm, MC)
                            .multiply(sign, MC)
                            .multiply(bd(pabD), MC);
                    total = total.add(term, MC);
                }
            }
        }

        return total;
    }

    private double rectSumMonomial(double[][] S, int a, int b,
                                   int qx, int qy, int rcPix, int X, int Y) {
        int x1 = (int) Math.max(0L, (long) qx - rcPix);
        int y1 = (int) Math.max(0L, (long) qy - rcPix);
        int x2 = (int) Math.min(X - 1L, (long) qx + rcPix);
        int y2 = (int) Math.min(Y - 1L, (long) qy + rcPix);

        if (x1 > x2 || y1 > y2) {
            return 0.0;
        }

        int dim = (int) Math.round(Math.sqrt(S.length));
        int ab = a * dim + b;
        double[] ps = S[ab];
        int stride = Y + 1;

        int A = (x2 + 1) * stride + (y2 + 1);
        int B = x1 * stride + (y2 + 1);
        int Cc = (x2 + 1) * stride + y1;
        int D = x1 * stride + y1;

        return ps[A] - ps[B] - ps[Cc] + ps[D];
    }

    private double[] powTable(int v, int maxPow) {
        double[] p = new double[maxPow + 1];
        p[0] = 1.0;
        for (int i = 1; i <= maxPow; i++) {
            p[i] = p[i - 1] * v;
        }
        return p;
    }

    private BigDecimal[] powTableBD(int v, int maxPow) {
        BigDecimal[] p = new BigDecimal[maxPow + 1];
        p[0] = BigDecimal.ONE;
        BigDecimal bv = bd(v);
        for (int i = 1; i <= maxPow; i++) {
            p[i] = p[i - 1].multiply(bv, MC);
        }
        return p;
    }

    private static BigDecimal bd(double x) {
        return BigDecimal.valueOf(x);
    }

    private static BigDecimal bd(int x) {
        return BigDecimal.valueOf(x);
    }

    public static double[][] computeBinomialCoefficients(int u) {
        if (u < 0) {
            throw new IllegalArgumentException("u must be non-negative");
        }

        int maxN = 2 * u;
        double[][] coeffs = new double[maxN + 1][maxN + 1];

        for (int n = 0; n <= maxN; n++) {
            coeffs[n][0] = 1.0;
            coeffs[n][n] = 1.0;
            for (int k = 1; k < n; k++) {
                coeffs[n][k] = coeffs[n - 1][k - 1] + coeffs[n - 1][k];
            }
        }

        return coeffs;
    }
}
