package crossruntimebench.tests;

import crossruntimebench.Benchmark;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.statistics.StatisticalAnalysis;
import crossruntimebench.statistics.StatisticalResult;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * GATE-1.5 — FASE 1 (Stress Benchmark) + FASE 2 (Deterministic Math) — Java
 *
 * Usage: mvn exec:java -Dexec.mainClass=crossruntimebench.tests.StressBench
 */
public class StressBench {

    private static final BenchmarkConfig STRESS_CONFIG = new BenchmarkConfig.Builder()
        .withWarmupIterations(50)
        .withAdaptiveWarmup(true)
        .withMeasurementIterations(50)
        .withForks(1)
        .withForceGc(true)
        .withOutlierFilter(BenchmarkConfig.OutlierFilter.IQR)
        .withGcWaitTimeMs(100)
        .build();

    public static void main(String[] args) {
        run();
    }

    public static void run() {
        System.out.println("=== Java Stress Benchmark + Deterministic Math (GATE-1.5) ===");
        System.out.println();

        // Resolve output directory (workspace root/out)
        Path outDir;
        try {
            outDir = Paths.get(System.getProperty("user.dir")).resolve("../out").normalize();
            Files.createDirectories(outDir);
        } catch (IOException e) {
            throw new RuntimeException("Cannot create output directory: " + e.getMessage(), e);
        }

        // ── FASE 1: STRESS BENCHMARKS ──────────────────────────────────────────
        List<Map<String, Object>> stressResults = new ArrayList<>();

        System.out.println("[1/3] Sorting 10k...");
        BenchmarkResult sortResult = Benchmark.Run(() -> {
            int[] arr = new int[10000];
            for (int i = 0; i < 10000; i++) arr[i] = (i * 1103515245 + 12345) & 0x7fffffff;
            Arrays.sort(arr);
        }, STRESS_CONFIG);
        stressResults.add(buildResultMap("Sorting-10k", sortResult));
        printSummary("Sorting-10k", sortResult);

        System.out.println("[2/3] Arithmetic CPU...");
        BenchmarkResult arithResult = Benchmark.Run(() -> {
            double sum = 0;
            for (int i = 1; i <= 10000; i++) sum += Math.sqrt(i) * Math.log(i + 1);
            // blackhole
            if (sum < 0) System.out.print("");
        }, STRESS_CONFIG);
        stressResults.add(buildResultMap("Arithmetic-CPU", arithResult));
        printSummary("Arithmetic-CPU", arithResult);

        System.out.println("[3/3] Memory Allocation...");
        BenchmarkResult memResult = Benchmark.Run(() -> {
            List<int[]> list = new ArrayList<>(1000);
            for (int i = 0; i < 1000; i++) list.add(new int[]{i, i * 2, i * 3});
        }, STRESS_CONFIG);
        stressResults.add(buildResultMap("Memory-Alloc", memResult));
        printSummary("Memory-Alloc", memResult);

        Map<String, Object> stressOutput = new LinkedHashMap<>();
        stressOutput.put("runtime", "Java");
        stressOutput.put("version", System.getProperty("java.version"));
        stressOutput.put("date", java.time.Instant.now().toString());
        Map<String, Object> configMap = new LinkedHashMap<>();
        configMap.put("warmupIterations", STRESS_CONFIG.getWarmupIterations());
        configMap.put("measurementIterations", STRESS_CONFIG.getMeasurementIterations());
        configMap.put("forks", STRESS_CONFIG.getForks());
        configMap.put("adaptiveWarmup", STRESS_CONFIG.isAdaptiveWarmup());
        configMap.put("forceGc", STRESS_CONFIG.isForceGc());
        configMap.put("outlierFilter", STRESS_CONFIG.getOutlierFilter().toString());
        configMap.put("gcWaitTimeMs", STRESS_CONFIG.getGcWaitTimeMs());
        stressOutput.put("stressConfig", configMap);
        stressOutput.put("benchmarks", stressResults);

        Path stressPath = outDir.resolve("bench-java-stress.json");
        writeJson(stressPath, stressOutput);
        System.out.println("\n[FASE 1] Stress results -> " + stressPath);

        // ── FASE 2: DETERMINISTIC MATH ─────────────────────────────────────────
        System.out.println("\n=== Deterministic Math Cross-Check ===");
        double[] data = {100, 102, 98, 101, 99, 105, 97, 103, 100, 101};
        Map<String, Object> det = computeDeterministic(data);

        Path detPath = outDir.resolve("deterministic-java.json");
        writeJson(detPath, det);

        System.out.println("Dataset: " + Arrays.toString(data) + "  n=" + data.length);
        System.out.printf("mean           = %s%n", det.get("mean"));
        System.out.printf("varianceN1     = %.10f%n", det.get("varianceN1"));
        System.out.printf("stddevN1       = %.10f%n", det.get("stddevN1"));
        System.out.printf("sem            = %.10f%n", det.get("sem"));
        System.out.println("df             = " + det.get("df"));
        System.out.println("tValue         = " + det.get("tValue"));
        System.out.printf("marginOfError  = %.10f%n", det.get("marginOfError"));
        System.out.printf("ciLower        = %.10f%n", det.get("ciLower"));
        System.out.printf("ciUpper        = %.10f%n", det.get("ciUpper"));
        System.out.printf("cvPercent      = %.10f%n", det.get("cvPercent"));
        System.out.println("median         = " + det.get("median"));
        System.out.println("Q1=" + det.get("q1") + ", Q3=" + det.get("q3") + ", IQR=" + det.get("iqr"));
        System.out.println("IQR outliers   = " + det.get("iqrOutliers") +
            " (fences [" + det.get("iqrLower") + ", " + det.get("iqrUpper") + "])");
        System.out.printf("MAD outliers   = %s (MAD=%s, scaled=%.6f, thr=%.6f)%n",
            det.get("madOutliers"), det.get("mad"),
            (double) det.get("madScaled"), (double) det.get("madThreshold"));
        System.out.println("ZScore outliers= " + det.get("zscoreOutliers"));
        System.out.println("\n[FASE 2] Deterministic results -> " + detPath);
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    private static Map<String, Object> buildResultMap(String benchName, BenchmarkResult r) {
        Map<String, Object> m = new LinkedHashMap<>();
        // GATE-3: schemaVersion field for cross-runtime contract compliance
        m.put("schemaVersion", "1.0.0");
        m.put("benchmarkName", benchName);
        m.put("meanNs", r.getMeanNs());
        m.put("medianNs", r.getMedianNs());
        m.put("stddevNs", r.getStdDevNs());
        m.put("cvPercent", r.getCvPercent());
        m.put("sampleCount", r.getSampleCount());
        m.put("ciLowerNs", r.getConfidenceIntervalLowerNs());
        m.put("ciUpperNs", r.getConfidenceIntervalUpperNs());
        m.put("filteredOutliers", r.getFilteredOutliers());
        // BY DESIGN: Java hasAnomalies() = true only when GC or CPU anomalies corroborate drift.
        // Drift alone (GradualIncrease/GradualDecrease) does NOT set hasAnomalies=true in the Java engine.
        // This is intentional — drift at LOW severity is expected JVM JIT/GC ramp behaviour.
        m.put("hasAnomalies", r.hasAnomalies());
        m.put("driftType", r.getDriftType());
        // GATE-3: normalize anomalySeverity to TitleCase ("LOW" -> "Low") for cross-runtime parity
        m.put("anomalySeverity", toTitleCase(r.getAnomalySeverity()));
        // GATE-3: HardwareCounters stub — JVM does not expose PMU via standard APIs
        Map<String, Object> hwCounters = new LinkedHashMap<>();
        hwCounters.put("isAvailable", false);
        hwCounters.put("note", "PLATFORM: Java does not expose PMU counters via standard JVM APIs");
        m.put("hardwareCounters", hwCounters);
        return m;
    }

    /** Convert string to TitleCase: "LOW" -> "Low", "NONE" -> "None" */
    private static String toTitleCase(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }

    private static void printSummary(String label, BenchmarkResult r) {
        System.out.println("  [" + label + "]");
        System.out.printf("    MeanNs          = %.2f%n", r.getMeanNs());
        System.out.printf("    StddevNs        = %.2f%n", r.getStdDevNs());
        System.out.printf("    CV%%             = %.3f%n", r.getCvPercent());
        System.out.printf("    IC95            = [%.2f, %.2f]%n",
            (double) r.getConfidenceIntervalLowerNs(), (double) r.getConfidenceIntervalUpperNs());
        System.out.println("    Samples         = " + r.getSampleCount());
        System.out.println("    FilteredOutliers= " + r.getFilteredOutliers());
        System.out.println("    HasAnomalies    = " + r.hasAnomalies() + "  (" + r.getDriftType() + ")");
    }

    private static Map<String, Object> computeDeterministic(double[] data) {
        int n = data.length;
        StatisticalResult stats = StatisticalAnalysis.analyzeMeasurements(data);

        double mean     = stats.getMean();
        double variance = stats.getVariance();
        double stddev   = stats.getStandardDeviation();
        double sem      = stats.getStandardErrorMean();
        int df          = n - 1;
        double tValue   = StatisticalAnalysis.getTValueStatic(df);
        double moe      = tValue * sem;
        double ciLower  = mean - moe;
        double ciUpper  = mean + moe;
        double cv       = (stddev / mean) * 100.0;
        double throughput = 1e9 / mean;

        double q1       = stats.getQ1();
        double q3       = stats.getQ3();
        double iqr      = q3 - q1;
        double iqrLow   = q1 - 1.5 * iqr;
        double iqrHigh  = q3 + 1.5 * iqr;
        int iqrOut      = (int) Arrays.stream(data).filter(v -> v < iqrLow || v > iqrHigh).count();

        double median   = stats.getMedian();
        double[] devs   = Arrays.stream(data).map(v -> Math.abs(v - median)).sorted().toArray();
        double mad      = devs.length % 2 == 0
            ? (devs[devs.length / 2 - 1] + devs[devs.length / 2]) / 2.0
            : devs[devs.length / 2];
        double madScaled   = mad / 0.6745;
        double madThreshold= 3.0 * madScaled;
        int madOut      = (int) Arrays.stream(data)
            .filter(v -> Math.abs(v - median) / 0.6745 > madThreshold).count();

        int zsOut       = (int) Arrays.stream(data)
            .filter(v -> Math.abs(0.6745 * (v - mean) / stddev) > 3.5).count();

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("runtime", "Java");
        m.put("dataset", data);
        m.put("n", n);
        m.put("mean", mean);
        m.put("varianceN1", variance);
        m.put("stddevN1", stddev);
        m.put("sem", sem);
        m.put("df", df);
        m.put("tValue", tValue);
        m.put("marginOfError", moe);
        m.put("ciLower", ciLower);
        m.put("ciUpper", ciUpper);
        m.put("cvPercent", cv);
        m.put("median", median);
        m.put("q1", q1);
        m.put("q3", q3);
        m.put("iqr", iqr);
        m.put("min", stats.getMinimum());
        m.put("max", stats.getMaximum());
        m.put("throughput", throughput);
        m.put("iqrLower", iqrLow);
        m.put("iqrUpper", iqrHigh);
        m.put("iqrOutliers", iqrOut);
        m.put("mad", mad);
        m.put("madScaled", madScaled);
        m.put("madThreshold", madThreshold);
        m.put("madOutliers", madOut);
        m.put("zscoreOutliers", zsOut);
        return m;
    }

    private static void writeJson(Path path, Object obj) {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try (Writer w = Files.newBufferedWriter(path)) {
            gson.toJson(obj, w);
        } catch (IOException e) {
            throw new RuntimeException("Cannot write JSON to " + path + ": " + e.getMessage(), e);
        }
    }
}
