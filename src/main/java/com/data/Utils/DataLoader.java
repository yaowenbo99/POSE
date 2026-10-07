package com.data.Utils;

import com.monitorjbl.xlsx.StreamingReader;
import org.apache.poi.ss.usermodel.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class DataLoader {
    public List<Integer> getAvailableColumns(String file) throws Exception {
        List<String> headers;
        if (csv(file)) {
            try (BufferedReader reader = Files.newBufferedReader(Paths.get(file), StandardCharsets.UTF_8)) {
                String line = reader.readLine();
                headers = line == null ? Collections.emptyList() : Arrays.asList(line.split(",", -1));
            }
        } else {
            requireXlsx(file);
            try (InputStream input = Files.newInputStream(Paths.get(file)); Workbook book = workbook(input)) {
                Iterator<Row> rows = book.getSheetAt(0).iterator();
                headers = rows.hasNext() ? headers(rows.next()) : Collections.emptyList();
            }
        }
        return select(headers, null, null);
    }

    public double[][] loadData(String file, Integer limit, List<String> names) throws Exception {
        return load(file, limit, names, null);
    }

    public double[][] loadDataByIndices(String file, Integer limit, List<Integer> indices) throws Exception {
        return load(file, limit, null, indices);
    }

    private double[][] load(String file, Integer limit, List<String> names, List<Integer> requested) throws Exception {
        List<double[]> result = new ArrayList<>();
        if (csv(file)) {
            try (BufferedReader reader = Files.newBufferedReader(Paths.get(file), StandardCharsets.UTF_8)) {
                String line = reader.readLine();
                if (line == null) return new double[0][];
                List<Integer> columns = select(Arrays.asList(line.split(",", -1)), names, requested);
                while ((line = reader.readLine()) != null && (limit == null || result.size() < limit)) {
                    Cancellation.check();
                    String[] parts = line.split(",", -1);
                    double[] values = new double[columns.size()];
                    boolean valid = true;
                    for (int i = 0; i < columns.size(); i++) {
                        int col = columns.get(i);
                        try {
                            if (col >= parts.length) { valid = false; break; }
                            values[i] = Double.parseDouble(parts[col].trim());
                            if (!Double.isFinite(values[i])) { valid = false; break; }
                        } catch (NumberFormatException e) { valid = false; break; }
                    }
                    if (valid) result.add(values);
                }
            }
        } else {
            requireXlsx(file);
            try (InputStream input = Files.newInputStream(Paths.get(file)); Workbook book = workbook(input)) {
                Iterator<Row> rows = book.getSheetAt(0).iterator();
                if (!rows.hasNext()) return new double[0][];
                List<Integer> columns = select(headers(rows.next()), names, requested);
                DataFormatter formatter = new DataFormatter();
                while (rows.hasNext() && (limit == null || result.size() < limit)) {
                    Cancellation.check();
                    Row row = rows.next();
                    double[] values = new double[columns.size()];
                    boolean valid = true;
                    for (int i = 0; i < columns.size(); i++) {
                        Double value = numeric(row.getCell(columns.get(i)), formatter);
                        if (value == null || !Double.isFinite(value)) { valid = false; break; }
                        values[i] = value;
                    }
                    if (valid) result.add(values);
                }
            }
        }
        return result.toArray(new double[0][]);
    }

    private static List<Integer> select(List<String> headers, List<String> names, List<Integer> requested) {
        List<Integer> selected = new ArrayList<>();
        if (requested != null) selected.addAll(requested);
        else if (names != null && !names.isEmpty()) {
            for (String name : names) {
                int found = -1;
                for (int i = 0; i < headers.size(); i++) if (headers.get(i).trim().equals(name)) { found = i; break; }
                if (found < 0) throw new IllegalArgumentException("No column named: " + name);
                selected.add(found);
            }
        } else for (int i = 0; i < headers.size(); i++) if (!headers.get(i).trim().isEmpty()) selected.add(i);
        Set<Integer> seen = new HashSet<>();
        for (int col : selected) {
            if (col < 0 || col >= headers.size() || headers.get(col).trim().isEmpty() || !seen.add(col)) throw new IllegalArgumentException("Invalid or repeated column index: " + col);
        }
        return selected;
    }

    private static List<String> headers(Row row) {
        List<String> result = new ArrayList<>();
        DataFormatter formatter = new DataFormatter();
        for (int i = 0; i < row.getLastCellNum(); i++) result.add(formatter.formatCellValue(row.getCell(i)).trim());
        return result;
    }
    private static Double numeric(Cell cell, DataFormatter formatter) {
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.NUMERIC || cell.getCellType() == CellType.FORMULA) return cell.getNumericCellValue();
            if (cell.getCellType() == CellType.STRING) return Double.valueOf(cell.getStringCellValue().trim());
        } catch (RuntimeException e) {
            try { return Double.valueOf(formatter.formatCellValue(cell).trim()); }
            catch (RuntimeException ignored) { return null; }
        }
        return null;
    }
    private static Workbook workbook(InputStream input) { return StreamingReader.builder().rowCacheSize(1000).bufferSize(4096).open(input); }
    private static boolean csv(String file) { return file.toLowerCase(Locale.ROOT).endsWith(".csv"); }
    private static void requireXlsx(String file) {
        if (!file.toLowerCase(Locale.ROOT).endsWith(".xlsx")) throw new IllegalArgumentException("Expected CSV or XLSX input");
    }
}
