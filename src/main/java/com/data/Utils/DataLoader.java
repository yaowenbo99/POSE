package com.data.Utils;

import com.monitorjbl.xlsx.StreamingReader;
import org.apache.poi.ss.usermodel.*;

import java.io.*;
import java.util.*;


public class DataLoader {
    public double[][] loadData(String filePath, Integer nrow, List<String> useCols) throws Exception {

        if (filePath.endsWith(".csv")) {
            return loadCSV(filePath, nrow, useCols);
        }

        try (InputStream is = new FileInputStream(filePath); Workbook wb = StreamingReader.builder().rowCacheSize(1000)
                .bufferSize(4096).open(is)) {

            Sheet sheet = wb.getSheetAt(0);
            Iterator<Row> rowIt = sheet.iterator();
            if (!rowIt.hasNext()) {
                return new double[0][0];
            }

            Row header = rowIt.next();
            Map<String, Integer> nameToIndex = new LinkedHashMap<>();
            DataFormatter fmt = new DataFormatter();
            for (int c = 0; c < header.getLastCellNum(); c++) {
                Cell cell = header.getCell(c);
                String colName = fmt.formatCellValue(cell).trim();
                if (!colName.isEmpty()) {
                    nameToIndex.put(colName, c);
                }
            }

            List<Integer> colIdx;
            if (useCols == null || useCols.isEmpty()) {

                colIdx = new ArrayList<>(nameToIndex.values());
            } else {
                colIdx = new ArrayList<>();
                for (String name : useCols) {
                    Integer idx = nameToIndex.get(name);
                    if (idx == null) {
                        throw new IllegalArgumentException("No name exists: " + name);
                    }
                    colIdx.add(idx);
                }
            }

            List<double[]> rows = new ArrayList<>();
            int taken = 0;
            while (rowIt.hasNext()) {
                if (nrow != null && taken >= nrow) break;

                Row r = rowIt.next();
                double[] vals = new double[colIdx.size()];
                boolean bad = false;

                for (int i = 0; i < colIdx.size(); i++) {
                    int c = colIdx.get(i);
                    Cell cell = r.getCell(c);
                    if (cell == null) {
                        bad = true;
                        break;
                    }

                    Double v = getNumeric(cell, fmt);
                    if (v == null || v.isNaN() || v.isInfinite()) {
                        bad = true;
                        break;
                    }
                    vals[i] = v;
                }

                if (!bad) {
                    rows.add(vals);
                    taken++;
                }
            }
            return rows.toArray(new double[0][]);
        }
    }

    private double[][] loadCSV(String filePath, Integer nrow, List<String> useCols) {

        List<double[]> rows = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(filePath))) {
            String headerLine = br.readLine();
            if (headerLine == null) return new double[0][0];

            String[] headers = headerLine.split(",");
            Map<String, Integer> nameToIndex = new LinkedHashMap<>();
            for (int i = 0; i < headers.length; i++) {
                nameToIndex.put(headers[i].trim(), i);
            }

            List<Integer> colIdx;
            if (useCols == null || useCols.isEmpty()) {
                colIdx = new ArrayList<>(nameToIndex.values());
            } else {
                colIdx = new ArrayList<>();
                for (String name : useCols) {
                    Integer idx = nameToIndex.get(name);
                    if (idx == null) throw new IllegalArgumentException("No name exists: " + name);
                    colIdx.add(idx);
                }
            }

            String line;
            int taken = 0;
            while ((line = br.readLine()) != null) {
                if (nrow != null && taken >= nrow) break;

                String[] parts = line.split(",");
                double[] vals = new double[colIdx.size()];
                boolean bad = false;

                for (int i = 0; i < colIdx.size(); i++) {
                    int c = colIdx.get(i);
                    if (c >= parts.length) {
                        bad = true;
                        break;
                    }
                    String s = parts[c].trim();
                    if (s.isEmpty()) {
                        bad = true;
                        break;
                    }
                    try {
                        vals[i] = Double.parseDouble(s);
                    } catch (Exception e) {
                        bad = true;
                        break;
                    }
                }

                if (!bad) {
                    rows.add(vals);
                    taken++;
                }
            }
        } catch (FileNotFoundException e) {
            throw new RuntimeException(e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return rows.toArray(new double[0][]);
    }

    private static Double getNumeric(Cell cell, DataFormatter fmt) {

        if (cell == null) return null;
        switch (cell.getCellType()) {
            case NUMERIC:
                return cell.getNumericCellValue();
            case STRING:
                String s = cell.getStringCellValue().trim();
                if (s.isEmpty()) return null;
                try {
                    return Double.parseDouble(s);
                } catch (Exception e) {
                    return null;
                }
            case FORMULA:
                try {
                    return cell.getNumericCellValue();
                } catch (Exception e) {
                    String fs = fmt.formatCellValue(cell);
                    try {
                        return Double.parseDouble(fs.trim());
                    } catch (Exception ex) {
                        return null;
                    }
                }
            default:
                return null;
        }
    }
}
