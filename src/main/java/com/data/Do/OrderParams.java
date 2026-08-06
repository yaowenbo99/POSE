package com.data.Do;

import lombok.Data;

@Data
public class OrderParams {

    int methodId;
    double bandwidth;
    double errorA;
    double weight;
    int u;
    double rho;
    double rC;
    double bestLambda;

    public OrderParams(int methodId, double bandwidth, double weight, double errorA) {
        this.methodId = methodId;
        this.bandwidth = bandwidth;
        this.weight = weight;
        this.errorA = errorA;

        double[] lambdaValues = linspace(1e-6, 1.0 - 1e-6, 1000);

        int bestU = Integer.MAX_VALUE;
        double bestRc = 0.0;
        double bestLambda = Double.NaN;
        double bestRho = Double.NaN;

        for (double lambda : lambdaValues) {

            double cutErr = lambda * errorA / weight;
            double r_c = bandwidth * Math.sqrt(-2.0 * Math.log(cutErr));

            double funcErr = (1.0 - lambda) * errorA;

            int innerU;
            double innerRho = Double.NaN;

            if (methodId == 1) {
                // Taylor
                innerU = computeTaylorOrder(r_c, funcErr);
            } else if (methodId == 2) {
                // Chebyshev
                ChebyResult cr = computeChebyOrder(r_c, funcErr);
                innerU = cr.order;
                innerRho = cr.bestRho;
            } else {
                throw new IllegalArgumentException("Invalid methodId: " + methodId + " (1=Taylor, 2=Chebyshev)");
            }

            // pick the lambda that minimizes u
            if (innerU < bestU) {
                bestU = innerU;
                bestRc = r_c;
                bestLambda = lambda;
                bestRho = innerRho;
            }
        }

        this.u = bestU;
        this.rC = bestRc;
        this.bestLambda = bestLambda;
        this.rho = bestRho;

    }

    private ChebyResult computeChebyOrder(double r_c, double error) {
        double beta = computeChebyshevBeta(r_c, this.bandwidth);

        double[] rhoValues = linspace(1.01, 400.0, 10000);

        double bestU = Double.POSITIVE_INFINITY;
        double bestRho = Double.NaN;

        for (double rho : rhoValues) {
            double logRho = Math.log(rho);
            if (logRho <= 0) continue;

            double numerator = Math.log((2.0 * this.weight) / ((rho - 1.0) * error)) + 0.5 * beta * (rho + 1.0 / rho) - beta;

            double uCand = Math.ceil(numerator / logRho);
            if (uCand < 0) uCand = 0;

            if (uCand < bestU) {
                bestU = uCand;
                bestRho = rho;
            }
        }

        return new ChebyResult((int) bestU, bestRho);
    }

    public static double computeChebyshevBeta(double r_c, double bandwidth) {
        return (r_c * r_c) / (2.0 * bandwidth * bandwidth);
    }


    private int computeTaylorOrder(double r_c, double error) {
        double x = (r_c * r_c) / (this.bandwidth * this.bandwidth);

        int t = 1;
        double bound = this.weight * x;

        while (bound > error) {
            t++;
            bound = bound * x / t;
            if (t > 10000) break;
        }

        return Math.max(0, t - 1);
    }

    private double[] linspace(double start, double end, int num) {
        double[] arr = new double[num];
        if (num == 1) {
            arr[0] = start;
            return arr;
        }
        double step = (end - start) / (num - 1);
        for (int i = 0; i < num; i++) {
            arr[i] = start + step * i;
        }
        return arr;
    }

    private static class ChebyResult {
        int order;
        double bestRho;

        ChebyResult(int order, double bestRho) {
            this.order = order;
            this.bestRho = bestRho;
        }
    }

}
