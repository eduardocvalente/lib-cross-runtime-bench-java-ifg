package crossruntimebench.tests;

import crossruntimebench.statistics.StatisticalAnalysis;
import crossruntimebench.statistics.StatisticalResult;
import crossruntimebench.statistics.OutlierFilterResult;
import crossruntimebench.config.BenchmarkConfig.OutlierFilter;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Stage 5 - Matriz A: Edge Cases Estatísticos (Java)
 * Micro-harness que testa apenas StatisticalAnalysis
 */
public class MatrixAStats {

    static class TestCase {
        String id;
        String name;
        double[] data;
        
        TestCase(String id, String name, double[] data) {
            this.id = id;
            this.name = name;
            this.data = data;
        }
    }

    static class TestResult {
        String caseId;
        String name;
        int inputLength;
        String runtime = "Java";
        Map<String, Object> stats;
        Map<String, Object> outliers;
        Map<String, String> error;
    }

    private static final TestCase[] MATRIX_A_CASES = {
        new TestCase("A1", "Empty array", new double[]{}),
        new TestCase("A2", "Single element", new double[]{100}),
        new TestCase("A3", "Two identical", new double[]{100, 100}),
        new TestCase("A4", "All zeros", new double[]{0, 0, 0, 0, 0}),
        new TestCase("A5", "Normal sequence", new double[]{1, 2, 3, 4, 5}),
        new TestCase("A6", "With outlier", new double[]{1, 1, 1, 1, 1000}),
        new TestCase("A7", "Negative values", new double[]{-5, -4, -3, -2, -1}),
        new TestCase("A8", "Large values", new double[]{9e15, 9e15 - 1, 9e15 - 2}),
        new TestCase("A9", "Large dataset (n=10000)", generateLargeDataset())
    };

    private static double[] generateLargeDataset() {
        double[] data = new double[10000];
        for (int i = 0; i < 10000; i++) {
            data[i] = 100 + (i % 100);
        }
        return data;
    }

    private static Object serializeValue(double v) {
        if (Double.isNaN(v)) return "NaN";
        if (Double.isInfinite(v)) return v > 0 ? "Infinity" : "-Infinity";
        return v;
    }

    private static TestResult runCase(TestCase testCase) {
        TestResult result = new TestResult();
        result.caseId = testCase.id;
        result.name = testCase.name;
        result.inputLength = testCase.data.length;

        // Test analyzeMeasurements
        try {
            StatisticalResult stats = StatisticalAnalysis.analyzeMeasurements(testCase.data);
            
            result.stats = new LinkedHashMap<>();
            result.stats.put("sampleCount", stats.getSampleCount());
            result.stats.put("mean", serializeValue(stats.getMean()));
            result.stats.put("median", serializeValue(stats.getMedian()));
            result.stats.put("variance", serializeValue(stats.getVariance()));
            result.stats.put("stddev", serializeValue(stats.getStandardDeviation()));
            result.stats.put("cvPercent", serializeValue(stats.getCoefficientOfVariation()));
            result.stats.put("q1", serializeValue(stats.getQ1()));
            result.stats.put("q3", serializeValue(stats.getQ3()));
            result.stats.put("iqr", serializeValue(stats.getIQR()));
            result.stats.put("min", serializeValue(stats.getMinimum()));
            result.stats.put("max", serializeValue(stats.getMaximum()));
            
            Map<String, Object> ci = new LinkedHashMap<>();
            ci.put("lower", serializeValue(stats.getConfidenceInterval95().getLower()));
            ci.put("upper", serializeValue(stats.getConfidenceInterval95().getUpper()));
            result.stats.put("confidenceInterval", ci);
            
            result.stats.put("marginOfErrorPercent", serializeValue(stats.getRelativeMarginalError()));
            result.stats.put("throughput", serializeValue(stats.getMean() > 0 ? 1e9 / stats.getMean() : 0));
            
        } catch (Exception e) {
            result.error = new LinkedHashMap<>();
            result.error.put("type", e.getClass().getSimpleName());
            result.error.put("message", e.getMessage());
        }

        // Test filterOutliers (if enough data)
        if (testCase.data.length >= 3 && result.error == null) {
            try {
                OutlierFilterResult filtered = StatisticalAnalysis.filterOutliers(testCase.data, OutlierFilter.IQR);
                result.outliers = new LinkedHashMap<>();
                result.outliers.put("method", "IQR");
                result.outliers.put("originalCount", testCase.data.length);
                result.outliers.put("filteredCount", filtered.getFilteredMeasurements().length);
                result.outliers.put("outliersRemoved", filtered.getOutliersCount());
                result.outliers.put("outlierPercentage", filtered.getOutlierPercentage());
            } catch (Exception e) {
                result.outliers = new LinkedHashMap<>();
                result.outliers.put("error", e.getMessage());
            }
        }

        return result;
    }

    public static void main(String[] args) {
        System.out.println("=== Stage 5 - Matriz A: Edge Cases Estatísticos (Java) ===\n");

        List<TestResult> results = new ArrayList<>();
        
        for (TestCase testCase : MATRIX_A_CASES) {
            System.out.println("[" + testCase.id + "] " + testCase.name + "...");
            TestResult result = runCase(testCase);
            results.add(result);
            
            if (result.error != null) {
                System.out.println("  ERROR: " + result.error.get("type") + ": " + result.error.get("message"));
            } else {
                System.out.println("  Mean=" + result.stats.get("mean") + ", StdDev=" + result.stats.get("stddev") + ", CV%=" + result.stats.get("cvPercent"));
                if (result.outliers != null && !result.outliers.containsKey("error")) {
                    System.out.println("  Outliers: " + result.outliers.get("outliersRemoved") + " removed (" + result.outliers.get("outlierPercentage") + "%)");
                }
            }
        }

        // Save results
        try {
            Path outDir = Paths.get("out");
            Files.createDirectories(outDir);
            
            Gson gson = new GsonBuilder().setPrettyPrinting().serializeSpecialFloatingPointValues().create();
            String json = gson.toJson(results);
            
            Path outPath = outDir.resolve("matrix-a-java.json");
            Files.writeString(outPath, json);
            System.out.println("\nResults saved to: " + outPath);
        } catch (IOException e) {
            System.err.println("Failed to save results: " + e.getMessage());
        }

        // Summary
        long errors = results.stream().filter(r -> r.error != null).count();
        long passed = results.stream().filter(r -> r.error == null).count();
        System.out.println("\nSummary: " + passed + " PASS, " + errors + " ERROR");
    }
}
