package com.data.Utils;

import org.json.JSONObject;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Paths;


public class SaveResult {
    public static void writeResult(double[][] kdeMatrix, String save_path) {

        String methodName = null;
        String dataSetName = null;

        // Please replace the following name as you want:
        // methodName = ""
        // dataSetName = ""

        System.out.println("Saving " + methodName + " to " + save_path);

        String outDir = save_path + "/" + dataSetName + "-" + "/" + methodName + "/";
        File directory = new File(outDir);
        if (!directory.exists()) directory.mkdirs();

        String fileName = methodName + ".json";
        // Write the result to json
        writeToJson(kdeMatrix, fileName, outDir);
        // Write log info
        String logPath = Paths.get(outDir, methodName + "log.txt").toString();
        File logFile = new File(logPath);
        try {
            logFile.createNewFile();
            BufferedWriter out = new BufferedWriter(new FileWriter(logFile));
            out.write("Dataset name: " + dataSetName);
            out.newLine();
            out.newLine();
            out.write("Save path: " + outDir);
            out.newLine();
            out.write("----------------------------------------\r\n");
            out.newLine();
            out.write("----------------------------------------\n");
            out.newLine();
            out.flush();
            out.close();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static void writeToJson(double[][] kdeMatrix, String fileName, String outDir) {

        String savaPath = Paths.get(outDir, fileName).toString();

        JSONObject root = new JSONObject();
        int index = 1;
        for (int i = 0; i < kdeMatrix.length; i++) {
            for (int j = 0; j < kdeMatrix[i].length; j++) {
                double value = kdeMatrix[i][j];
                if (value > 0) {
                    JSONObject data = new JSONObject();
                    data.put("x", j);
                    data.put("y", i);
                    data.put("density", value);
                    String dataString = "data" + index;
                    index += 1;
                    root.put(dataString, data);
                }
            }
        }
        try {
            FileWriter fileWriter = new FileWriter(savaPath);
            fileWriter.write(root.toString(4));
            fileWriter.flush();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}