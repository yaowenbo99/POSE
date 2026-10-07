package com.data.Do;

final class IfgtExpansion {
    private final int p;
    private final double[][] coefficients;
    private final double[][] correction;
    private final double[] recurrenceX, recurrenceY;

    IfgtExpansion(int p) {
        this.p = p;
        coefficients = new double[p][]; correction = new double[p][];
        for (int ax = 0; ax < p; ax++) {
            coefficients[ax] = new double[p - ax]; correction[ax] = new double[p - ax];
        }
        recurrenceX = new double[p]; recurrenceY = new double[p];
    }

    void add(double x, double y, double weight) {

        double base = weight * Math.exp(-(x * x + y * y));
        recurrenceX[0] = 1; recurrenceY[0] = 1;
        for (int a = 1; a < p; a++) {
            recurrenceX[a] = finite(recurrenceX[a - 1] * (2 * x / a));
            recurrenceY[a] = finite(recurrenceY[a - 1] * (2 * y / a));
        }
        for (int ax = 0; ax < p; ax++) for (int ay = 0; ay < p - ax; ay++) {
            double term = finite(base * recurrenceX[ax] * recurrenceY[ay]) - correction[ax][ay];
            double next = finite(coefficients[ax][ay] + term);
            correction[ax][ay] = (next - coefficients[ax][ay]) - term;
            coefficients[ax][ay] = next;
        }
    }

    double evaluate(double x, double y) {
        double polynomial = 0;
        for (int ax = p - 1; ax >= 0; ax--) {
            double row = coefficients[ax][p - ax - 1];
            for (int ay = p - ax - 2; ay >= 0; ay--) row = finite(row * y + coefficients[ax][ay]);
            polynomial = finite(polynomial * x + row);
        }

        return finite(Math.exp(-(x * x + y * y)) * polynomial);
    }

    private static double finite(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("IFGT Taylor arithmetic exceeded finite range");
        return value;
    }
}
