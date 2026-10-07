package com.data.Do;


final class IfgtParameters {
    static final int MAX_ORDER = 512;
    private static final int MAX_ESTIMATED_ORDER = 1 << 26;
    private static final double[] LOG_FACTORIAL = new double[16385];
    static { for (int p = 2; p < LOG_FACTORIAL.length; p++) LOG_FACTORIAL[p] = LOG_FACTORIAL[p - 1] + Math.log(p); }
    final int k;
    final int estimatedOrder;
    final double cutoff;
    final double estimatedCost;
    final int candidates;

    private IfgtParameters(int k, int p, double cutoff, double cost, int candidates) {
        this.k = k; this.estimatedOrder = p; this.cutoff = cutoff;
        this.estimatedCost = cost; this.candidates = candidates;
    }

    static IfgtParameters select(int n, double range, double s, double eta) {
        double r = Math.min(range, s * Math.sqrt(-Math.log(eta)));
        int limit = Math.max(1, (int)Math.min(n, Math.ceil(20 * (range / s))));
        int bestK = limit;
        int bestP = searchOrder(1 / Math.sqrt(limit), r, s, eta, MAX_ESTIMATED_ORDER);
        if (bestP == 0) throw new IllegalArgumentException("IFGT estimated parameter order exceeds guarded search range");
        double best = cost(limit, bestP, r);
        for (int k = 1; k < limit; k++) {
            double a = 1 / Math.sqrt(k);
            double neighbors = Math.min((r / a) * (r / a), k);
            double availableTerms = (best - Math.log(k)) / (1 + neighbors);


            int pLimit = (int)Math.min(MAX_ESTIMATED_ORDER,
                    Math.max(0, Math.floor((Math.sqrt(1 + 8 * availableTerms) - 1) / 2) + 1));
            if (pLimit < 1) continue;
            int p = searchOrder(a, r, s, eta, pLimit);
            if (p == 0) {
                if (pLimit == MAX_ESTIMATED_ORDER && cost(k, pLimit, r) <= best)
                    throw new IllegalArgumentException("IFGT cheaper parameter candidate exceeds guarded search range");
                continue;
            }
            double c = cost(k, p, r);
            if (c < best || (c == best && k < bestK)) { best = c; bestK = k; bestP = p; }
        }
        return new IfgtParameters(bestK, bestP, r, best, limit);
    }

    static int order(double a, double r, double s, double eta) {
        int p = searchOrder(a, r, s, eta, MAX_ORDER);
        if (p != 0) return p;
        throw new IllegalArgumentException("IFGT needs Taylor order above reliability limit " + MAX_ORDER);
    }

    private static int searchOrder(double a, double r, double s, double eta, int limit) {
        if (a == 0) return 1;
        double logEta = Math.log(eta);
        if (logBound(1, a, r, s) <= logEta) return 1;
        int lower = 1, upper = 2;
        while (upper < limit && logBound(upper, a, r, s) > logEta) {
            lower = upper; upper = Math.min(limit, upper * 2);
        }
        upper = Math.min(upper, limit);
        if (logBound(upper, a, r, s) > logEta) return 0;


        while (lower + 1 < upper) {
            int mid = lower + (upper - lower) / 2;
            if (logBound(mid, a, r, s) <= logEta) upper = mid; else lower = mid;
        }
        return upper;
    }

    static double logBound(int p, double a, double r, double s) {
        if (a == 0) return Double.NEGATIVE_INFINITY;
        double scaledA = a / s;
        double scaledB = Math.min(0.5 * scaledA + 0.5 * Math.hypot(scaledA, Math.sqrt(2.0 * p)),
                r / s + scaledA);
        if (!Double.isFinite(scaledA) || !Double.isFinite(scaledB)) return Double.POSITIVE_INFINITY;
        double delta = scaledA - scaledB;
        return p * (Math.log(2) + Math.log(scaledA) + Math.log(scaledB))
                - logFactorial(p) - delta * delta;
    }

    private static double logFactorial(int p) {
        if (p < LOG_FACTORIAL.length) return LOG_FACTORIAL[p];
        return (p + 0.5) * Math.log(p) - p + 0.5 * Math.log(2 * Math.PI) + 1 / (12.0 * p + 1);
    }

    static int terms(int p) { return p * (p + 1) / 2; }
    private static double cost(int k, int p, double r) {
        double a = 1 / Math.sqrt(k);
        return Math.log(k) + (1 + Math.min((r / a) * (r / a), k)) * (p * (p + 1.0) / 2);
    }
}
