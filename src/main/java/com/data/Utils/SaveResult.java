package com.data.Utils;
import com.data.RunConfig;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Stream;
public final class SaveResult {
    private SaveResult() {}
    public static void writeDensity(double[][] matrix,Path directory) throws IOException {
        Path temporary=directory.resolve("density.json.part");
        try {
            try(BufferedWriter writer=Files.newBufferedWriter(temporary,StandardCharsets.UTF_8)) {
                writer.write("{\n"); long index=0;
                for(int y=0;y<matrix.length;y++) {
                    Cancellation.check();
                    for(int x=0;x<matrix[y].length;x++) {
                        double value=matrix[y][x];
                        if(!Double.isFinite(value)) throw new ArithmeticException("Nonfinite density output");
                        if(value<=0) continue;
                        if(index>0) writer.write(",\n");
                        writer.write("\"data"+(++index)+"\":{\"x\":"+x+",\"y\":"+y+",\"density\":"+Double.toString(value)+"}");
                    }
                }
                writer.write("\n}\n");
            }
            Files.move(temporary,directory.resolve("density.json"),StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temporary); }
    }
    public static void writeMetadata(JSONObject report,RuntimeBreakdown timing,Path directory) throws IOException {
        StringBuilder csv=new StringBuilder("axis_pair,start_x,end_x,pixel_visits,occupied_pixels,bandwidth,order,radius");
        for(String component:RuntimeBreakdown.COMPONENTS) csv.append(',').append(component);
        csv.append('\n');
        for(RuntimeBreakdown.Pair pair:timing.pairs) {
            csv.append(pair.index).append(',').append(pair.startX).append(',').append(pair.endX).append(',')
                    .append(pair.visits).append(',').append(pair.occupied).append(',').append(pair.bandwidth)
                    .append(',').append(pair.order).append(',').append(pair.radius);
            for(long nanos:pair.breakdown().toNanos().values()) csv.append(',').append(nanos/1e9);
            csv.append('\n');
        }
        Files.write(directory.resolve("axis-pair-times.csv"),csv.toString().getBytes(StandardCharsets.UTF_8));
        if(!timing.parallel) {
            StringBuilder runtimeBreak=new StringBuilder("component,nanoseconds,seconds\n");
            for(Map.Entry<String,Long> entry:timing.runtimeBreakNanos().entrySet())
                runtimeBreak.append(entry.getKey()).append(',').append(entry.getValue()).append(',').append(entry.getValue()/1e9).append('\n');
            runtimeBreak.append("Total,").append(timing.endToEndNs).append(',').append(timing.endToEndNs/1e9).append('\n');
            Files.write(directory.resolve("runtimeBreak.csv"),runtimeBreak.toString().getBytes(StandardCharsets.UTF_8));
        }
        report.put("status","completed");
        writeJson(report,directory.resolve("run.json"));
    }
    public static void writeJson(JSONObject record,Path path) throws IOException {
        Files.write(path,formatJson(record,0).getBytes(StandardCharsets.UTF_8));
    }
    private static String formatJson(Object value,int depth) {
        if(value instanceof JSONObject) {
            JSONObject object=(JSONObject)value;
            List<String> keys=new ArrayList<>(object.keySet());
            if(keys.size()==RuntimeBreakdown.COMPONENTS.size() && keys.containsAll(RuntimeBreakdown.COMPONENTS))
                keys=new ArrayList<>(RuntimeBreakdown.COMPONENTS);
            else Collections.sort(keys);
            List<String> entries=new ArrayList<>();
            for(String key:keys) entries.add(JSONObject.quote(key)+": "+formatJson(object.get(key),depth+1));
            return formatEntries(entries,depth,"{","}");
        }
        if(value instanceof JSONArray) {
            JSONArray array=(JSONArray)value;
            List<String> entries=new ArrayList<>();
            for(int i=0;i<array.length();i++) entries.add(formatJson(array.get(i),depth+1));
            return formatEntries(entries,depth,"[","]");
        }
        return JSONObject.valueToString(value);
    }
    private static String formatEntries(List<String> entries,int depth,String open,String close) {
        if(entries.isEmpty()) return open+close;
        String indentation=String.join("",Collections.nCopies(depth,"  "));
        return open+"\n"+indentation+"  "+String.join(",\n"+indentation+"  ",entries)+"\n"+indentation+close;
    }
    public static JSONObject environment() throws Exception {
        Path code=Paths.get(RunConfig.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        if(Files.isDirectory(code)) {
            List<Path> classes=new ArrayList<>();
            try(Stream<Path> paths=Files.walk(code)) { paths.filter(p->p.toString().endsWith(".class")).sorted().forEach(classes::add); }
            for(Path file:classes) { digest.update(code.relativize(file).toString().getBytes(StandardCharsets.UTF_8)); updateHash(digest,file); }
        } else updateHash(digest,code);
        return new JSONObject().put("java_runtime",System.getProperty("java.runtime.version"))
                .put("java_vm",System.getProperty("java.vm.name")).put("os",System.getProperty("os.name"))
                .put("os_version",System.getProperty("os.version")).put("architecture",System.getProperty("os.arch"))
                .put("available_processors",Runtime.getRuntime().availableProcessors()).put("maximum_heap_bytes",Runtime.getRuntime().maxMemory())
                .put("jvm_arguments",ManagementFactory.getRuntimeMXBean().getInputArguments())
                .put("implementation_sha256",hex(digest.digest())).put("implementation_hash_kind",Files.isDirectory(code)?"compiled_class_files":"executable_jar");
    }
    public static String sha256(Path file) throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256"); updateHash(digest,file); return hex(digest.digest());
    }
    private static void updateHash(MessageDigest digest,Path file) throws IOException {
        try(InputStream input=Files.newInputStream(file)) {
            byte[] buffer=new byte[65536]; int read;
            while((read=input.read(buffer))!=-1) { Cancellation.check(); digest.update(buffer,0,read); }
        }
    }
    private static String hex(byte[] bytes) { StringBuilder text=new StringBuilder(); for(byte value:bytes) text.append(String.format(Locale.ROOT,"%02x",value&255)); return text.toString(); }
}
