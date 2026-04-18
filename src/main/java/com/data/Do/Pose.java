package com.data.Do;

import java.util.List;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

public class Pose {
    int methodId;                 // 1: Taylor, 2: Chebyshev
    OrderParams params;
    int xRes;                     // full x-range for this axis pair
    int yRes;
    List<Pixel> pJ;               // full pixel set P_j for this axis pair
    double bandwidthForPair;

    private static final MathContext MC = new MathContext(200, RoundingMode.HALF_UP);

    public Pose(int methodId, OrderParams params, int xRes, int yRes, List<Pixel> pJ, double bandwidthForPair) {
        this.methodId = methodId;
        this.params = params;
        this.xRes = xRes;
        this.yRes = yRes;
        this.pJ = pJ;
        this.bandwidthForPair = bandwidthForPair;
    }

    public void run(PixelSet localSet, int startX, int endX, OrderParams params) {
        final int u = params.getU();
        final int maxPow = 2 * u;
        final int fullX = this.xRes;
        final int Y = this.yRes;

        if (pJ == null || pJ.isEmpty()) {
            return;
        }

        final double rcReal = params.getRC();
        final int rcPix = (int) Math.floor(rcReal + 1e-12);

        // Binomial coefficients up to 2u
        final double[][] C = computeBinomialCoefficients(u);

        double[] aTaylor = null;
        ChebCoefficients cheb = null;

        if (this.methodId == 1) {
            aTaylor = prepareTaylorCoefficients(u, this.bandwidthForPair);
        } else if (this.methodId == 2) {
            cheb = prepareChebyshevCoefficients(u, rcReal, this.bandwidthForPair);
        } else {
            throw new IllegalArgumentException("Unknown methodId: " + this.methodId);
        }

        final int pjSize = this.pJ.size();

        // ------------------------------------------------------------
        // Prefix-sum set construction
        // ------------------------------------------------------------
        double[][] S = null;

        if (this.methodId == 2) {
            S = buildPrefixSumSetFull(this.pJ, fullX, Y, maxPow);
        } else {
            // NOTE:
            // Taylor: prefix-sum set SHOULD be built/queried using BigDecimal
            S = buildPrefixSumSetFull(this.pJ, fullX, Y, maxPow);
        }

        int left = Math.max(0, startX);
        int right = Math.min(endX, fullX - 1);

        for (int qx = left; qx <= right; qx++) {
            double[] qxPow = powTable(qx, maxPow);

            for (int qy = 0; qy < Y; qy++) {
                double density;

                if (this.methodId == 1) {
                    // Taylor:
                    density = evaluateTaylorAtQ(
                            S, C, aTaylor, qx, qy, rcPix, fullX, Y, params.getWeight(), pjSize
                    );
                } else {
                    double[] qyPow = powTable(qy, maxPow);
                    density = evaluateChebyshevAtQ(
                            S, C, cheb.alpha, cheb.expMinusBeta,
                            qxPow, qyPow, qx, qy, rcPix, fullX, Y, params.getWeight(), pjSize
                    );
                }
                if (density != 0.0) {
                    localSet.getPixels()[qx][qy].addDensity(density);
                }
            }
        }
    }

    private double[] prepareTaylorCoefficients(int u, double h) {
        double[] a = new double[u + 1];
        double twoH2 = 2.0 * h * h;

        a[0] = 1.0;
        for (int k = 1; k <= u; k++) {
            a[k] = -a[k - 1] / (k * twoH2);
        }
        return a;
    }

    private static class ChebCoefficients {
        final double[] alpha;      // alpha_t, t=0..u
        final double expMinusBeta; // exp(-beta)
        final double beta;

        ChebCoefficients(double[] alpha, double expMinusBeta, double beta) {
            this.alpha = alpha;
            this.expMinusBeta = expMinusBeta;
            this.beta = beta;
        }
    }

    private ChebCoefficients prepareChebyshevCoefficients(int u, double r_c, double h) {
        double beta = (r_c * r_c) / (2.0 * h * h);
        double expMinusBeta = Math.exp(-beta);

        double[] b = chebyshevCoefficientsExp(u, beta);
        double[][] c = chebyshevPowerCoefficients(u);

        double[] alpha = new double[u + 1];

        double[] invRcPow2t = new double[u + 1];
        invRcPow2t[0] = 1.0;
        double rc2 = r_c * r_c;
        for (int t = 1; t <= u; t++) {
            invRcPow2t[t] = invRcPow2t[t - 1] / rc2;
        }

        double[][] binom = computeBinomialCoefficients(u);

        for (int t = 0; t <= u; t++) {
            double sum = 0.0;
            for (int k = t; k <= u; k++) {
                for (int v = t; v <= k; v++) {
                    double sign = (((v - t) & 1) == 0) ? 1.0 : -1.0;
                    sum += b[k] * c[k][v] * binom[v][t] * invRcPow2t[t] * sign;
                }
            }
            alpha[t] = sum;
        }

        return new ChebCoefficients(alpha, expMinusBeta, beta);
    }

    private double[] chebyshevCoefficientsExp(int u, double beta) {
        int n = Math.max(200, 20 * (u + 1));
        double[] b = new double[u + 1];

        for (int j = 1; j <= n; j++) {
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

    private double[][] buildPrefixSumSetFull(List<Pixel> pixels, int X, int Y, int maxPow) {
        int stride = Y + 1;
        int size = (X + 1) * (Y + 1);

        int dim = maxPow + 1;
        double[][] S = new double[dim * dim][size];

        for (Pixel p : pixels) {
            int x = p.getX();
            int y = p.getY();

            if (x < 0 || x >= X || y < 0 || y >= Y) {
                continue;
            }

            double[] pxPow = powTable(x, maxPow);
            double[] pyPow = powTable(y, maxPow);

            int baseIdx = (x + 1) * stride + (y + 1);

            for (int a = 0; a <= maxPow; a++) {
                double pxa = pxPow[a];
                int rowBase = a * dim;
                for (int b = 0; b <= maxPow; b++) {
                    S[rowBase + b][baseIdx] += pxa * pyPow[b];
                }
            }
        }

        for (int ab = 0; ab < S.length; ab++) {
            double[] arr = S[ab];

            for (int x = 1; x <= X; x++) {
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
                                        int qx, int qy, int rcPix, int X, int Y, double w, int pjSize) {
        int u = alpha.length - 1;
        double sum = 0.0;

        for (int t = 0; t <= u; t++) {
            double distSum = distPowSum(S, C, qxPow, qyPow, qx, qy, rcPix, X, Y, t);
            sum += alpha[t] * distSum;
        }

        return (w * expMinusBeta / (double) pjSize) * sum;
    }

    private double evaluateTaylorAtQ(double[][] S, double[][] C, double[] aTaylor,
                                     int qx, int qy, int rcPix, int X, int Y, double w, int pjSize) {
        int u = aTaylor.length - 1;
        int maxPow = 2 * u;

        double[] qxPow = powTable(qx, maxPow);
        double[] qyPow = powTable(qy, maxPow);

        double sum = 0.0;
        for (int k = 0; k <= u; k++) {
            double distSum = distPowSum(S, C, qxPow, qyPow, qx, qy, rcPix, X, Y, k);
            sum += aTaylor[k] * distSum;
        }

        return (w / (double) pjSize) * sum;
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

    private double rectSumMonomial(double[][] S, int a, int b,
                                   int qx, int qy, int rcPix, int X, int Y) {
        int x1 = Math.max(0, qx - rcPix);
        int y1 = Math.max(0, qy - rcPix);
        int x2 = Math.min(X - 1, qx + rcPix);
        int y2 = Math.min(Y - 1, qy + rcPix);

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