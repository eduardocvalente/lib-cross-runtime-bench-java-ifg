package crossruntimebench.tests;

import crossruntimebench.statistics.StatisticalAnalysis;
import crossruntimebench.statistics.StatisticalResult;
import crossruntimebench.statistics.OutlierFilterResult;
import crossruntimebench.config.BenchmarkConfig.OutlierFilter;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * Edge-Cases Test Harness for StatisticalAnalysis (Stage 5)
 * 
 * Tests edge cases to ensure parity with C# baseline.
 * Run: mvn exec:java -Dexec.mainClass="crossruntimebench.tests.StatsEdgeCaseRunner"
 */
public class StatsEdgeCaseRunner {
    
    static class EdgeCase {
        String id;
        String name;
        double[] data;
        
        EdgeCase(String id, String name, double[] data) {
            this.id = id;
            this.name = name;
            this.data = data;
        }
    }
    
    static class TestResult {
        String caseId;
        String name;
        double[] input;
        int inputLength;
        String runtime = "Java";
        Map<String, Object> stats;
        Map<String, Object> outliers;
        Map<String, String> error;
    }
    
    private static final EdgeCase[] EDGE_CASES = {
        new EdgeCase("EMPTY", "n=0 (empty array)", new double[]{}),
        new EdgeCase("SINGLE", "n=1 (single element)", new double[]{100}),
        new EdgeCase("ZEROS", "mean=0 (all zeros)", new double[]{0, 0, 0, 0, 0}),
        new EdgeCase("EXTREME", "extreme values (1, 1e12, 1, 1, 1)", new double[]{1, 1e12, 1, 1, 1}),
        new EdgeCase("NEGATIVE", "negative values", new double[]{-5, -1, -3, -2, -4}),
        new EdgeCase("IDENTICAL", "all identical (stddev=0)", new double[]{100, 100, 100, 100, 100}),
        new EdgeCase("IQR_N2", "IQR with n=2", new double[]{100, 200}),
        new EdgeCase("IQR_N3", "IQR with n=3", new double[]{100, 150, 200}),
        new EdgeCase("IQR_N4", "IQR with n=4", new double[]{100, 150, 200, 250}),
        new EdgeCase("IQR_N5", "IQR with n=5", new double[]{100, 150, 200, 250, 300}),
        new EdgeCase("NORMAL", "normal case (10 elements)", new double[]{100, 110, 105, 95, 102, 108, 97, 103, 106, 99})
    };
    
    private static TestResult runEdgeCase(EdgeCase testCase) {
        TestResult result = new TestResult();
        result.caseId = testCase.id;
        result.name = testCase.name;
        result.input = testCase.data;
        result.inputLength = testCase.data.length;
        
        try {
            StatisticalResult stats = StatisticalAnalysis.analyzeMeasurements(testCase.data);
            
            result.stats = new LinkedHashMap<>();
            result.stats.put("sampleCount", stats.getSampleCount());
            result.stats.put("meanNs", Double.isNaN(stats.getMean()) ? "NaN" : stats.getMean());
            result.stats.put("medianNs", Double.isNaN(stats.getMedian()) ? "NaN" : stats.getMedian());
            result.stats.put("stddevNs", Double.isNaN(stats.getStandardDeviation()) ? "NaN" : stats.getStandardDeviation());
            result.stats.put("variance", Double.isNaN(stats.getVariance()) ? "NaN" : stats.getVariance());
            result.stats.put("cvPercent", Double.isNaN(stats.getCoefficientOfVariation()) ? "NaN" : stats.getCoefficientOfVariation());
            result.stats.put("q1", Double.isNaN(stats.getQ1()) ? "NaN" : stats.getQ1());
            result.stats.put("q3", Double.isNaN(stats.getQ3()) ? "NaN" : stats.getQ3());
            result.stats.put("iqr", Double.isNaN(stats.getIQR()) ? "NaN" : stats.getIQR());
            result.stats.put("min", stats.getMinimum());
            result.stats.put("max", stats.getMaximum());
            
            double ciLower = stats.getConfidenceInterval95().getLower();
            double ciUpper = stats.getConfidenceInterval95().getUpper();
            result.stats.put("confidenceIntervalLower", Double.isNaN(ciLower) ? "NaN" : 
                (Double.isInfinite(ciLower) ? (ciLower > 0 ? "Infinity" : "-Infinity") : ciLower));
            result.stats.put("confidenceIntervalUpper", Double.isNaN(ciUpper) ? "NaN" : 
                (Double.isInfinite(ciUpper) ? (ciUpper > 0 ? "Infinity" : "-Infinity") : ciUpper));
            
            double marginError = stats.getRelativeMarginalError();
            if (Double.isNaN(marginError)) {
                result.stats.put("marginOfErrorPercent", "NaN");
            } else if (Double.isInfinite(marginError)) {
                result.stats.put("marginOfErrorPercent", marginError > 0 ? "Infinity" : "-Infinity");
            } else {
                result.stats.put("marginOfErrorPercent", marginError);
            }
            
        } catch (Exception e) {
            result.error = new LinkedHashMap<>();
            result.error.put("type", e.getClass().getSimpleName());
            result.error.put("message", e.getMessage());
        }
        
        // Try outlier filter if enough data
        if (testCase.data.length >= 3) {
            try {
                OutlierFilterResult filtered = StatisticalAnalysis.filterOutliers(testCase.data, OutlierFilter.IQR);
                result.outliers = new LinkedHashMap<>();
                result.outliers.put("method", "IQR");
                result.outliers.put("outliersRemoved", filtered.getOutliersCount());
                result.outliers.put("outlierPercentage", filtered.getOutlierPercentage());
                result.outliers.put("filteredCount", filtered.getFilteredMeasurements().length);
            } catch (Exception e) {
                result.outliers = new LinkedHashMap<>();
                result.outliers.put("error", e.getMessage());
            }
        }
        
        return result;
    }
    
    public static void main(String[] args) {
        System.out.println("=== Java StatisticalAnalysis Edge Cases ===\n");
        
        List<TestResult> results = new ArrayList<>();
        
        for (EdgeCase testCase : EDGE_CASES) {
            System.out.println("[" + testCase.id + "] " + testCase.name + "...");
            TestResult result = runEdgeCase(testCase);
            results.add(result);
            
            if (result.error != null) {
                System.out.println("  ERROR: " + result.error.get("type") + ": " + result.error.get("message"));
            } else {
                System.out.println("  Mean: " + result.stats.get("meanNs") + 
                                 ", StdDev: " + result.stats.get("stddevNs") + 
                                 ", CV%: " + result.stats.get("cvPercent"));
            }
        }
        
        // Save results to JSON
        String outputDir = "edge-case-results";
        try {
            Files.createDirectories(Paths.get(outputDir));
            
            // Use serializeSpecialFloatingPointValues to handle NaN and Infinity
            Gson gson = new GsonBuilder()
                .setPrettyPrinting()
                .serializeNulls()
                .serializeSpecialFloatingPointValues()
                .create();
            String json = gson.toJson(results);
            
            String outputPath = outputDir + "/java-stats-edgecases.json";
            try (FileWriter writer = new FileWriter(outputPath)) {
                writer.write(json);
            }
            System.out.println("\nResults saved to: " + outputPath);
            
        } catch (IOException e) {
            System.err.println("Failed to save results: " + e.getMessage());
        }
        
        // Summary
        long errors = results.stream().filter(r -> r.error != null).count();
        long passed = results.stream().filter(r -> r.error == null).count();
        System.out.println("\nSummary: " + passed + " PASS, " + errors + " EXPECTED ERRORS");
    }
}
