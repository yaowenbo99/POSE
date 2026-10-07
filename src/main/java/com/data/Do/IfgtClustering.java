package com.data.Do;

import java.util.Arrays;

final class IfgtClustering {
    private static final int LEAF_SIZE = 16;
    final int[] centers, assignment;
    final double[] nearestSquared;
    long distanceEvaluations;
    long nodeVisits;
    private final int[] x, y, permutation;
    private final Node root;

    IfgtClustering(int[] x, int[] y, int k) {
        if (x.length == 0 || x.length != y.length || k < 1 || k > x.length)
            throw new IllegalArgumentException("invalid IFGT clustering dimensions");
        this.x = x; this.y = y;
        centers = new int[k]; assignment = new int[x.length];
        nearestSquared = new double[x.length];
        Arrays.fill(nearestSquared, Double.POSITIVE_INFINITY);
        permutation = new int[x.length];
        for (int i = 0; i < x.length; i++) permutation[i] = i;
        root = build(0, x.length, 0);
        int next = 0;
        for (int c = 0; c < k; c++) {
            centers[c] = next;
            update(root, x[next], y[next], c);
            next = root.maxIndex;
        }
    }

    private Node build(int from, int to, int depth) {
        Node n = new Node(from, to);
        for (int j = from; j < to; j++) {
            int i = permutation[j];
            n.minX = Math.min(n.minX, x[i]); n.maxX = Math.max(n.maxX, x[i]);
            n.minY = Math.min(n.minY, y[i]); n.maxY = Math.max(n.maxY, y[i]);
            n.maxIndex = Math.min(n.maxIndex, i);
        }
        if (to - from > LEAF_SIZE) {
            int mid = (from + to) >>> 1;
            select(from, to - 1, mid, depth & 1);
            n.left = build(from, mid, depth + 1); n.right = build(mid, to, depth + 1);
        }
        return n;
    }


    private void select(int low, int high, int target, int axis) {
        while (low < high) {
            int pivot = permutation[(low + high) >>> 1], i = low, j = high;
            while (i <= j) {
                while (compare(permutation[i], pivot, axis) < 0) i++;
                while (compare(permutation[j], pivot, axis) > 0) j--;
                if (i <= j) { int tmp = permutation[i]; permutation[i++] = permutation[j]; permutation[j--] = tmp; }
            }
            if (target <= j) high = j;
            else if (target >= i) low = i;
            else return;
        }
    }

    private int compare(int a, int b, int axis) {
        int first = Integer.compare(axis == 0 ? x[a] : y[a], axis == 0 ? x[b] : y[b]);
        return first != 0 ? first : Integer.compare(a, b);
    }

    private void update(Node n, int cx, int cy, int cluster) {
        nodeVisits++;
        double dx = cx < n.minX ? (double)n.minX - cx : cx > n.maxX ? (double)cx - n.maxX : 0;
        double dy = cy < n.minY ? (double)n.minY - cy : cy > n.maxY ? (double)cy - n.maxY : 0;
        if (dx * dx + dy * dy >= n.maxDistance) return;
        n.maxDistance = -1; n.maxIndex = Integer.MAX_VALUE;
        if (n.left == null) {
            for (int j = n.from; j < n.to; j++) {
                int i = permutation[j];
                dx = (double)x[i] - cx; dy = (double)y[i] - cy;
                double distance = dx * dx + dy * dy;
                distanceEvaluations++;
                if (distance < nearestSquared[i]) { nearestSquared[i] = distance; assignment[i] = cluster; }
                include(n, nearestSquared[i], i);
            }
        } else {
            update(n.left, cx, cy, cluster); update(n.right, cx, cy, cluster);
            include(n, n.left.maxDistance, n.left.maxIndex); include(n, n.right.maxDistance, n.right.maxIndex);
        }
    }

    private static void include(Node n, double d, int i) {
        if (d > n.maxDistance || (d == n.maxDistance && i < n.maxIndex)) { n.maxDistance = d; n.maxIndex = i; }
    }

    private static final class Node {
        final int from, to;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        double maxDistance = Double.POSITIVE_INFINITY;
        int maxIndex = Integer.MAX_VALUE;
        Node left, right;
        Node(int from, int to) { this.from = from; this.to = to; }
    }
}
