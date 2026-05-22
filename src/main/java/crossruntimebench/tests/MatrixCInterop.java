package crossruntimebench.tests;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/**
 * Stage 5 - Matriz C: JSON Interoperability Test (Java)
 * Tests: 1) Generate benchmark JSON, 2) Parse other runtime JSONs, 3) Verify PascalCase
 */
public class MatrixCInterop {

    static class TestResult {
        String testId;
        boolean pass;
        String note;
        
        TestResult(String id, boolean pass, String note) {
            this.testId = id;
            this.pass = pass;
            this.note = note;
        }
    }

    public static void main(String[] args) {
        System.out.println("=== Stage 5 - Matriz C: JSON Interoperability (Java) ===\n");
        
        List<TestResult> results = new ArrayList<>();
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        
        // C1: Generate a minimal benchmark JSON using PascalCase
        JsonObject benchmarkJson = new JsonObject();
        benchmarkJson.addProperty("ExportDate", Instant.now().toString());
        benchmarkJson.addProperty("LibraryVersion", "1.0.0");
        benchmarkJson.addProperty("BenchmarkName", "MatrixCTest");
        
        JsonObject metrics = new JsonObject();
        metrics.addProperty("MeanNanoseconds", 1000.5);
        metrics.addProperty("MedianNanoseconds", 995.2);
        metrics.addProperty("StandardDeviationNanoseconds", 50.3);
        metrics.addProperty("CoefficientOfVariationPercent", 5.03);
        metrics.addProperty("IterationCount", 100);
        metrics.addProperty("MinNanoseconds", 900.1);
        metrics.addProperty("MaxNanoseconds", 1200.8);
        metrics.addProperty("ThroughputOpsPerSecond", 1000000.0);
        
        JsonObject confidenceInterval = new JsonObject();
        confidenceInterval.addProperty("Lower", 980.2);
        confidenceInterval.addProperty("Upper", 1020.8);
        confidenceInterval.addProperty("ConfidenceLevel", 0.95);
        metrics.add("ConfidenceInterval", confidenceInterval);
        
        JsonObject quality = new JsonObject();
        quality.addProperty("OutlierDetectionMethod", "IQR");
        quality.addProperty("OutliersRemovedCount", 5);
        quality.addProperty("OutliersRemovedPercent", 5.0);
        quality.addProperty("CvClassification", "Good");
        quality.addProperty("MeasurementReliability", "High");
        metrics.add("Quality", quality);
        
        benchmarkJson.add("Metrics", metrics);
        
        JsonObject config = new JsonObject();
        config.addProperty("WarmupIterations", 100);
        config.addProperty("MeasurementIterations", 100);
        config.addProperty("Forks", 3);
        config.addProperty("AdaptiveWarmup", true);
        config.addProperty("ForceGC", true);
        benchmarkJson.add("Configuration", config);
        
        JsonObject environment = new JsonObject();
        environment.addProperty("RuntimeName", "Java");
        environment.addProperty("RuntimeVersion", System.getProperty("java.version"));
        environment.addProperty("OsName", System.getProperty("os.name"));
        environment.addProperty("OsVersion", System.getProperty("os.version"));
        environment.addProperty("CpuModel", "Test CPU");
        environment.addProperty("CpuCores", Runtime.getRuntime().availableProcessors());
        benchmarkJson.add("Environment", environment);
        
        // Save generated JSON
        try {
            Path outDir = Paths.get("out");
            Files.createDirectories(outDir);
            Path outPath = outDir.resolve("matrix-c-generated-java.json");
            Files.writeString(outPath, gson.toJson(benchmarkJson));
            System.out.println("[C1] Generated benchmark JSON: PASS");
            results.add(new TestResult("C1", true, "Generated to " + outPath));
        } catch (IOException e) {
            System.out.println("[C1] Generated benchmark JSON: FAIL - " + e.getMessage());
            results.add(new TestResult("C1", false, e.getMessage()));
        }
        
        // C2: Parse Node.js-generated JSON (if exists)
        Path nodeJsonPath = Paths.get("..", "lib-cross-runtime-bench-node", "out", "matrix-c-generated-node.json");
        if (Files.exists(nodeJsonPath)) {
            try {
                String nodeContent = Files.readString(nodeJsonPath);
                JsonObject nodeJson = JsonParser.parseString(nodeContent).getAsJsonObject();
                JsonObject nodeMetrics = nodeJson.has("Metrics") ? nodeJson.getAsJsonObject("Metrics") : null;
                boolean nodeHasMetrics = nodeMetrics != null && (
                    nodeMetrics.has("MeanNanoseconds") ||  // old flat format
                    nodeMetrics.has("Timing"));             // new nested format (schema v1.0.0)
                if (nodeJson.has("BenchmarkName") && nodeHasMetrics) {
                    System.out.println("[C2] Parse Node.js JSON: PASS");
                    results.add(new TestResult("C2", true, "Parsed successfully"));
                } else {
                    System.out.println("[C2] Parse Node.js JSON: FAIL (missing expected fields)");
                    results.add(new TestResult("C2", false, "Missing expected fields"));
                }
            } catch (Exception e) {
                System.out.println("[C2] Parse Node.js JSON: FAIL - " + e.getMessage());
                results.add(new TestResult("C2", false, e.getMessage()));
            }
        } else {
            System.out.println("[C2] Parse Node.js JSON: SKIPPED (file not found)");
            results.add(new TestResult("C2", false, "Node.js JSON not found - run Node.js test first"));
        }
        
        // C3: Parse C#-generated JSON (if exists)
        Path csharpJsonPath = Paths.get("..", "out", "matrix-c-generated-csharp.json");
        if (Files.exists(csharpJsonPath)) {
            try {
                String csharpContent = Files.readString(csharpJsonPath);
                JsonObject csharpJson = JsonParser.parseString(csharpContent).getAsJsonObject();
                if (csharpJson.has("BenchmarkName") && csharpJson.has("Metrics") && 
                    csharpJson.getAsJsonObject("Metrics").has("MeanNanoseconds")) {
                    System.out.println("[C3] Parse C# JSON: PASS");
                    results.add(new TestResult("C3", true, "Parsed successfully"));
                } else {
                    System.out.println("[C3] Parse C# JSON: FAIL (missing expected fields)");
                    results.add(new TestResult("C3", false, "Missing expected fields"));
                }
            } catch (Exception e) {
                System.out.println("[C3] Parse C# JSON: FAIL - " + e.getMessage());
                results.add(new TestResult("C3", false, e.getMessage()));
            }
        } else {
            System.out.println("[C3] Parse C# JSON: SKIPPED (file not found)");
            results.add(new TestResult("C3", false, "C# JSON not found - run C# test first"));
        }
        
        // C4: PascalCase field naming check
        boolean allPascalCase = benchmarkJson.has("ExportDate") && 
                                benchmarkJson.has("LibraryVersion") &&
                                benchmarkJson.has("BenchmarkName") && 
                                benchmarkJson.has("Metrics") &&
                                benchmarkJson.has("Configuration") && 
                                benchmarkJson.has("Environment");
        System.out.println("[C4] PascalCase field naming: " + (allPascalCase ? "PASS" : "FAIL"));
        results.add(new TestResult("C4", allPascalCase, "PascalCase fields verified"));
        
        // Save results
        try {
            JsonObject resultsJson = new JsonObject();
            resultsJson.addProperty("runtime", "Java");
            resultsJson.addProperty("testDate", Instant.now().toString());
            resultsJson.add("tests", gson.toJsonTree(results));
            
            Path resultsPath = Paths.get("out", "matrix-c-results-java.json");
            Files.writeString(resultsPath, gson.toJson(resultsJson));
            System.out.println("\nResults saved to: " + resultsPath);
        } catch (IOException e) {
            System.err.println("Failed to save results: " + e.getMessage());
        }
        
        // Summary
        long passed = results.stream().filter(r -> r.pass).count();
        System.out.println("\nSummary: " + passed + "/" + results.size() + " PASS");
    }
}
