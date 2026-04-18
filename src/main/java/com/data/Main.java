// File: src/main/java/com/data/Main.java
package com.data;

import com.data.Do.PixelSet;
import com.data.Utils.RgbImage;
import com.data.Utils.SaveResult;

import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class Main {

    public static void main(String[] args) {

        // ------------------------------------------------------------
        // 1) User-configurable CLI arguments (with defaults)
        // ------------------------------------------------------------
        // (1) Choose POSE instantiation:
        //     1 = POSE_Taylor
        //     2 = POSE_Chebyshev
        int methodId = Integer.parseInt(getArg(args, "--methodId", "2"));

        // (2) Choose dataset id (you can map id -> filename inside MainStart()).
        int datasetId = Integer.parseInt(getArg(args, "--datasetId", "1"));

        // (3) Number of rows to load (useful for scaling experiments).
        int nrows = Integer.parseInt(getArg(args, "--nrows", "768"));

        // (4) Visualization resolution.
        int x_res = Integer.parseInt(getArg(args, "--x_res", "640"));
        int y_res = Integer.parseInt(getArg(args, "--y_res", "480"));

        // (5) Error bound (epsilon).
        double errorA = Double.parseDouble(getArg(args, "--errorA", "0.1"));

        // (6) Weight (w).
        double weight = Double.parseDouble(getArg(args, "--weight", "1.0"));

        // (7) Optional timeout (seconds). This is NOT runtime measurement; just a safety guard.
        long timeoutSec = Long.parseLong(getArg(args, "--timeoutSec", "3600"));

        // ------------------------------------------------------------
        // 2) Fail-fast validation
        // ------------------------------------------------------------
        if (methodId != 1 && methodId != 2) {
            throw new IllegalArgumentException("Invalid --methodId: " + methodId + " (1=POSE_Taylor, 2=POSE_Chebyshev)");
        }
        if (nrows <= 0) throw new IllegalArgumentException("--nrows must be > 0");
        if (x_res <= 0 || y_res <= 0) throw new IllegalArgumentException("--x_res and --y_res must be > 0");
        if (errorA <= 0) throw new IllegalArgumentException("--errorA must be > 0");
        if (weight <= 0) throw new IllegalArgumentException("--weight must be > 0");
        if (timeoutSec <= 0) throw new IllegalArgumentException("--timeoutSec must be > 0");

        // ------------------------------------------------------------
        // 3) Other run-time configuration
        // ------------------------------------------------------------
        String interpolationMethod = "Bresenham";
        String save_path = "./result/";

        System.out.println("Program Start!");
        System.out.println("methodId=" + methodId
                + ", datasetId=" + datasetId
                + ", nrows=" + nrows
                + ", res=" + x_res + "x" + y_res
                + ", eps=" + errorA
                + ", w=" + weight
                + ", timeoutSec=" + timeoutSec);

        // ------------------------------------------------------------
        // 4) Build pipeline runner
        // ------------------------------------------------------------
        //
        // MainStart will:
        //   - load dataset
        //   - compute bandwidth via Scott's rule
        //   - compute Phase-I parameters (u, r_c, rho, etc.) via OrderParams
        //   - parallelize Phase-II across axis pairs
        //
        MainStart mainStart = new MainStart(
                methodId, datasetId, nrows, x_res, y_res,
                interpolationMethod, errorA, weight
        );

        // Optional: memory info before heavy work
        printMemoryUsage("Before Calculation");

        // ------------------------------------------------------------
        // 5) Run MainStart in a separate thread with timeout guard
        // ------------------------------------------------------------
        PixelSet pixelSet;
        Set<Integer> xInfo;

        FutureTask<PixelSet> task = new FutureTask<>(mainStart::run);
        Thread t = new Thread(task, "POSE-MainStart");
        t.start();

        try {
            pixelSet = task.get(timeoutSec, TimeUnit.SECONDS);

            // likely close to peak
            printMemoryUsage("After Calculation (Likely Peak)");

            // xInfo describes axis x-positions used for composing the final image
            xInfo = mainStart.getXInfo();

        } catch (TimeoutException e) {
            System.err.println("Error: Density calculation exceeded time limit of " + timeoutSec + " seconds. Terminating.");
            task.cancel(true);
            t.interrupt();
            return;
        } catch (ExecutionException e) {
            System.err.println("Error: Density calculation failed (ExecutionException).");
            e.getCause().printStackTrace();
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Error: Interrupted while waiting for result.");
            return;
        }

        // ------------------------------------------------------------
        // 6) Convert PixelSet -> density matrix (for saving / visualization)
        // ------------------------------------------------------------
        RgbImage rgbImage = new RgbImage(x_res, y_res, xInfo);
        double[][] kdeMatrix = rgbImage.transferDenistyToMatrix(pixelSet);

        // Optional: memory after building matrix
        printMemoryUsage("After Building Output Matrix");

        // ------------------------------------------------------------
        // 7) Write result
        // ------------------------------------------------------------
        //
        // If your SaveResult.writeResult(...) requires more metadata, you can extend this call accordingly.
        //
        SaveResult.writeResult(kdeMatrix, save_path);

        System.out.println("Program Complete!");
    }

    private static String getArg(String[] args, String key, String defaultVal) {
        for (int i = 0; i < args.length; i++) {
            if (key.equals(args[i]) && i + 1 < args.length) {
                return args[i + 1];
            }
        }
        return defaultVal;
    }

    private static void printMemoryUsage(String stage) {
        Runtime runtime = Runtime.getRuntime();
        System.gc(); // best-effort
        long usedMemory = runtime.totalMemory() - runtime.freeMemory();
        System.out.println("Memory Usage [" + stage + "]: " + (usedMemory / (1024 * 1024)) + " MB");
    }
}