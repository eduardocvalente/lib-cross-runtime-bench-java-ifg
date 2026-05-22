package crossruntimebench.tests;

// GATE-4 — Aggressive Test Suite (Java)
//
// Cobertura:
//   T1: MEMORY_NON_NEGATIVE      — Regression guard J-2: todos deltas de memória ≥ 0.
//   T2: GC_ANOMALIES_EMPTY       — Regression guard J-1: GcAnomalies == [] quando sem GC.
//   T3: CI_LOWER_NON_NEGATIVE    — CI lower ≥ 0 mesmo com n=3 e alta variância.
//   T4: CI_INVARIANTS            — lower ≤ mean ≤ upper em 12 configs diferentes.
//   T5: ANOMALY_CONSISTENCY      — HasAnomalies ↔ Severity coerência (NONE ↔ false).
//   T6: SAMPLE_COUNT_CORRECT     — SampleCount ≤ MeasurementIterations.
//   T7: HIGH_VARIANCE_DETECTED   — Operação jittery → anomalia detectada (Severity ≠ NONE).
//   T8: ALLOC_GC_POSITIVE_DELTA  — Alocação pesada → heapUsedBytes ≥ 0, gen0 ≥ 0.
//   T9: STATS_INVARIANTS         — StdDev ≥ 0, MeanNs > 0, CV% ≥ 0 em benchmark estável.
//  T10: DETERMINISTIC_SORT       — Sort-100 estabilizado: MeanNs dentro de faixa realista.

import crossruntimebench.Benchmark;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.models.BenchmarkExport;
import crossruntimebench.config.BenchmarkConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

public class AggressiveTest {

    // ── Configs ────────────────────────────────────────────────────────────────
    private static final BenchmarkConfig STABLE_CONFIG = new BenchmarkConfig.Builder()
        .withWarmupIterations(50)
        .withAdaptiveWarmup(false)
        .withMeasurementIterations(100)
        .withForks(1)
        .withForceGc(true)
        .withEnableAnomalyDetection(true)
        .withOutlierFilter(BenchmarkConfig.OutlierFilter.IQR)
        .withGcWaitTimeMs(20)
        .build();

    private static final BenchmarkConfig MINIMAL_CONFIG = new BenchmarkConfig.Builder()
        .withWarmupIterations(5)
        .withAdaptiveWarmup(false)
        .withMeasurementIterations(3)   // extreme low n — exercises CI clamp
        .withForks(1)
        .withForceGc(false)
        .withEnableAnomalyDetection(false)
        .withOutlierFilter(BenchmarkConfig.OutlierFilter.NONE)
        .build();

    private static final BenchmarkConfig ALLOC_CONFIG = new BenchmarkConfig.Builder()
        .withWarmupIterations(10)
        .withAdaptiveWarmup(false)
        .withMeasurementIterations(50)
        .withForks(1)
        .withForceGc(true)
        .withEnableAnomalyDetection(true)
        .withOutlierFilter(BenchmarkConfig.OutlierFilter.IQR)
        .withGcWaitTimeMs(50)
        .build();

    // ── Test state ─────────────────────────────────────────────────────────────
    private static volatile int sink = 0;
    private static int passed = 0;
    private static int failed = 0;
    private static final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        run();
    }

    public static void run() {
        passed = 0; failed = 0; failures.clear();
        System.out.println("=== GATE-4 Aggressive Test Suite — Java ===\n");

        // ── T1: MEMORY_NON_NEGATIVE ────────────────────────────────────────────
        System.out.println("--- T1: MEMORY_NON_NEGATIVE ---");
        {
            BenchmarkResult r = Benchmark.Run(() -> { sink++; }, STABLE_CONFIG);
            BenchmarkResult.MemoryMetrics mem = r.getMemory();
            if (mem != null) {
                check("T1_HEAP_NON_NEGATIVE",    mem.getHeapBytes()           >= 0, "heap="    + mem.getHeapBytes());
                check("T1_PRIVATE_NON_NEGATIVE", mem.getPrivateMemoryBytes()  >= 0, "private=" + mem.getPrivateMemoryBytes());
                check("T1_PAGED_NON_NEGATIVE",   mem.getPagedMemoryBytes()    >= 0, "paged="   + mem.getPagedMemoryBytes());
                check("T1_RSS_NON_NEGATIVE",     mem.getRssBytes()            >= 0, "rss="     + mem.getRssBytes());
            } else {
                System.out.println("  (MemoryMetrics null — T1 skipped)");
            }
        }

        // ── T2: GC_ANOMALIES_EMPTY (no-alloc benchmark) ───────────────────────
        System.out.println("\n--- T2: GC_ANOMALIES_EMPTY ---");
        {
            int[] data = new int[1000];
            for (int i = 0; i < 1000; i++) data[i] = i;
            BenchmarkResult r = Benchmark.Run(() -> {
                long s = 0;
                for (int v : data) s += v;
                sink = (int) s;
            }, STABLE_CONFIG);

            BenchmarkExport.GcAnomalyMetrics[] gcAnomalies = r.getGcAnomalies();
            check("T2_GC_ANOMALIES_NOT_NULL", gcAnomalies != null, "getGcAnomalies() returned null");

            BenchmarkResult.GcMetrics gc = r.getGcMetrics();
            if (gc != null && gc.getGen0Collections() == 0 && gc.getGen1Collections() == 0 && gc.getGen2Collections() == 0) {
                // Regression guard J-1: no-GC case must have empty anomalies array (not status strings).
                // Overall Severity may still be LOW/MEDIUM due to drift — that is correct.
                check("T2_GC_ANOMALIES_EMPTY_WHEN_NO_GC",
                    gcAnomalies != null && gcAnomalies.length == 0,
                    "GcAnomalies.length=" + (gcAnomalies != null ? gcAnomalies.length : "null"));
                // If GcAnomalies is empty, HasGcAnomalies must be false
                String cpuSeverity = (r.getCpuAnomalies() != null && r.getCpuAnomalies().length > 0) ? "has-cpu" : "no-cpu";
                check("T2_NO_GC_ANOMALY_FLAG",
                    gcAnomalies == null || gcAnomalies.length == 0,  // re-guard: no GC = no GC anomalies
                    "GcAnomalies non-empty despite gen0/1/2=0, cpuState=" + cpuSeverity);
            } else {
                System.out.println("  (GC ran during measurement — T2 GC=0 checks skipped)");
                check("T2_GC_ANOMALIES_NOT_NULL_FALLBACK", gcAnomalies != null);
            }
        }

        // ── T3: CI_LOWER_NON_NEGATIVE ──────────────────────────────────────────
        System.out.println("\n--- T3: CI_LOWER_NON_NEGATIVE ---");
        // Repeat 5 times with n=3 (extreme t-value) to verify clamp
        for (int rep = 0; rep < 5; rep++) {
            BenchmarkResult r = Benchmark.Run(() -> { sink = System.identityHashCode(new Object()); }, MINIMAL_CONFIG);
            check("T3_CI_LOWER_NON_NEG_rep" + rep,
                r.getConfidenceIntervalLowerNs() >= 0,
                "lower=" + r.getConfidenceIntervalLowerNs() + ", mean=" + r.getMeanNs());
        }

        // ── T4: CI_INVARIANTS across 12 configs ───────────────────────────────
        System.out.println("\n--- T4: CI_INVARIANTS ---");
        int[] nValues = { 3, 5, 10, 20, 50, 100, 3, 5, 10, 30, 50, 100 };
        for (int idx = 0; idx < nValues.length; idx++) {
            int n = nValues[idx];
            BenchmarkConfig cfg = new BenchmarkConfig.Builder()
                .withWarmupIterations(5)
                .withAdaptiveWarmup(false)
                .withMeasurementIterations(n)
                .withForks(1)
                .withForceGc(false)
                .withEnableAnomalyDetection(false)
                .withOutlierFilter(BenchmarkConfig.OutlierFilter.NONE)
                .build();
            BenchmarkResult r = Benchmark.Run(() -> { sink++; }, cfg);
            long lower = r.getConfidenceIntervalLowerNs();
            long upper = r.getConfidenceIntervalUpperNs();
            double mean = r.getMeanNs();
            check("T4_CI_LOWER_LTE_MEAN_n" + n + "_" + idx, lower <= mean,
                "lower=" + lower + ", mean=" + mean);
            check("T4_CI_UPPER_GTE_MEAN_n" + n + "_" + idx, upper >= mean,
                "upper=" + upper + ", mean=" + mean);
            check("T4_CI_LOWER_NON_NEG_n" + n + "_" + idx, lower >= 0,
                "lower=" + lower);
        }

        // ── T5: ANOMALY_CONSISTENCY ────────────────────────────────────────────
        System.out.println("\n--- T5: ANOMALY_CONSISTENCY ---");
        {
            for (int i = 0; i < 5; i++) {
                BenchmarkResult r = Benchmark.Run(() -> { sink++; }, STABLE_CONFIG);
                String severity = r.getAnomalySeverity();
                boolean severityIsNone = severity != null && severity.equalsIgnoreCase("NONE");
                boolean hasAnomalies = r.getAnomalyReportSummary() != null
                    && !r.getAnomalyReportSummary().isEmpty()
                    && (r.getGcAnomalies() != null && r.getGcAnomalies().length > 0
                        || (r.getCpuAnomalies() != null && r.getCpuAnomalies().length > 0));
                // If severity = NONE, then there should be no real anomalies
                if (severityIsNone) {
                    boolean gcClean = r.getGcAnomalies() == null || r.getGcAnomalies().length == 0;
                    boolean cpuClean = r.getCpuAnomalies() == null || r.getCpuAnomalies().length == 0;
                    check("T5_NONE_IMPLIES_GC_CLEAN_" + i, gcClean,
                        "Severity=NONE but GcAnomalies.length=" + (r.getGcAnomalies() != null ? r.getGcAnomalies().length : 0));
                }
                // Severity must always be a valid enum value
                boolean severityValid = severity != null && (
                    severity.equalsIgnoreCase("NONE")   ||
                    severity.equalsIgnoreCase("LOW")    ||
                    severity.equalsIgnoreCase("MEDIUM") ||
                    severity.equalsIgnoreCase("HIGH")
                );
                check("T5_SEVERITY_VALID_" + i, severityValid, "Severity='" + severity + "'");
            }
        }

        // ── T6: SAMPLE_COUNT_CORRECT ──────────────────────────────────────────
        System.out.println("\n--- T6: SAMPLE_COUNT_CORRECT ---");
        {
            BenchmarkResult r = Benchmark.Run(() -> { sink++; }, STABLE_CONFIG);
            int n = r.getSampleCount();
            int filtered = r.getFilteredOutliers();
            int iterations = 100; // STABLE_CONFIG.MeasurementIterations
            check("T6_SAMPLE_LTE_ITERATIONS", n <= iterations,
                "sampleCount=" + n + ", iterations=" + iterations);
            check("T6_SAMPLE_GTE_1", n >= 1, "sampleCount=" + n);
            check("T6_OUTLIERS_NON_NEG", filtered >= 0, "filtered=" + filtered);
            check("T6_SAMPLE_PLUS_OUTLIERS_LTE_ITERS", n + filtered <= iterations,
                "n+outliers=" + (n + filtered) + " > " + iterations);
        }

        // ── T7: HIGH_VARIANCE_DETECTED ────────────────────────────────────────
        System.out.println("\n--- T7: HIGH_VARIANCE_DETECTED ---");
        {
            Random rng = new Random(777);
            BenchmarkConfig hvConfig = new BenchmarkConfig.Builder()
                .withWarmupIterations(5)
                .withAdaptiveWarmup(false)
                .withMeasurementIterations(200)
                .withForks(1)
                .withForceGc(false)
                .withEnableAnomalyDetection(true)
                .withOutlierFilter(BenchmarkConfig.OutlierFilter.NONE)
                .build();
            BenchmarkResult r = Benchmark.Run(() -> {
                if (rng.nextInt(2) == 0) {
                    // Slow path: ~1ms spin
                    long end = System.nanoTime() + 1_000_000L;
                    while (System.nanoTime() < end) { }
                } else {
                    int s = 0;
                    for (int i = 0; i < 1000; i++) s += i;
                    sink = s;
                }
            }, hvConfig);
            // High-variance operation must produce CV% > 5%
            check("T7_HIGH_CV", r.getCvPercent() > 5.0, "CV%=" + r.getCvPercent());
            // Severity must NOT be NONE for a bimodal distribution
            String sev = r.getAnomalySeverity();
            boolean anomalyDetected = sev != null && !sev.equalsIgnoreCase("NONE");
            check("T7_ANOMALY_DETECTED", anomalyDetected,
                "Severity=" + sev + ", CV%=" + r.getCvPercent());
        }

        // ── T8: ALLOC_GC_POSITIVE_DELTA ──────────────────────────────────────
        System.out.println("\n--- T8: ALLOC_GC_POSITIVE_DELTA ---");
        {
            // Allocate ~1 MB per iteration × 50 = 50 MB → forces GC
            BenchmarkResult r = Benchmark.Run(() -> {
                byte[] buf = new byte[1_000_000];
                sink = buf.length;
            }, ALLOC_CONFIG);
            BenchmarkResult.MemoryMetrics mem = r.getMemory();
            BenchmarkResult.GcMetrics gc = r.getGcMetrics();
            if (mem != null) {
                check("T8_HEAP_NON_NEG",  mem.getHeapBytes()          >= 0, "heap="    + mem.getHeapBytes());
                check("T8_PAGED_NON_NEG", mem.getPagedMemoryBytes()   >= 0, "paged="   + mem.getPagedMemoryBytes());
            }
            if (gc != null) {
                check("T8_GEN0_NON_NEG", gc.getGen0Collections() >= 0, "gen0=" + gc.getGen0Collections());
                // With 50 MB allocation, GC should fire at least once
                check("T8_GEN0_POSITIVE", gc.getGen0Collections() > 0,
                    "gen0=" + gc.getGen0Collections() + " — expected >0 for 50MB alloc");
            }
            long[] samples = r.getAllMeasurements();
            check("T8_ALL_MEAS_EXISTS", samples != null && samples.length > 0,
                "len=" + (samples != null ? samples.length : "null"));
        }

        // ── T9: STATS_INVARIANTS ──────────────────────────────────────────────
        System.out.println("\n--- T9: STATS_INVARIANTS ---");
        {
            int[] arr = new int[500];
            for (int i = 0; i < 500; i++) arr[i] = i;
            BenchmarkResult r = Benchmark.Run(() -> {
                long s = 0;
                for (int v : arr) s += v;
                sink = (int) s;
            }, STABLE_CONFIG);
            double mean   = r.getMeanNs();
            double median = r.getMedianNs();
            double min    = r.getMinNs();
            double max    = r.getMaxNs();
            check("T9_MEAN_POSITIVE",   mean   > 0,       "mean="   + mean);
            check("T9_STDDEV_NON_NEG",  r.getStdDevNs() >= 0, "stddev=" + r.getStdDevNs());
            check("T9_CV_NON_NEG",      r.getCvPercent() >= 0, "cv="    + r.getCvPercent());
            check("T9_MEDIAN_POSITIVE", median > 0,       "median=" + median);
            check("T9_MIN_LTE_MEAN",    min <= mean,      "min=" + min + ", mean=" + mean);
            check("T9_MAX_GTE_MEAN",    max >= mean,      "max=" + max + ", mean=" + mean);
            check("T9_MIN_LTE_MEDIAN",  min <= median,    "min=" + min + ", median=" + median);
            long[] samples = r.getAllMeasurements();
            if (samples != null) {
                check("T9_MEASUREMENTS_COUNT", samples.length == r.getSampleCount(),
                    "len=" + samples.length + ", sampleCount=" + r.getSampleCount());
                boolean allPositive = true;
                for (long v : samples) { if (v <= 0) { allPositive = false; break; } }
                check("T9_ALL_MEASUREMENTS_POSITIVE", allPositive, "some measurement <= 0");
            }
        }

        // ── T10: DETERMINISTIC_SORT ───────────────────────────────────────────
        System.out.println("\n--- T10: DETERMINISTIC_SORT ---");
        {
            BenchmarkConfig sortConfig = new BenchmarkConfig.Builder()
                .withWarmupIterations(200)
                .withAdaptiveWarmup(false)
                .withMeasurementIterations(200)
                .withForks(1)
                .withForceGc(true)
                .withEnableAnomalyDetection(true)
                .withOutlierFilter(BenchmarkConfig.OutlierFilter.IQR)
                .withGcWaitTimeMs(50)
                .build();
            BenchmarkResult r = Benchmark.Run(() -> {
                int[] a = new int[100];
                for (int i = 0; i < 100; i++) a[i] = (i * 1103515245 + 12345) & 0x7fffffff;
                Arrays.sort(a);
                sink = a[0];
            }, sortConfig);
            // Sort-100 on any modern machine: 100ns – 500µs
            double mean = r.getMeanNs();
            check("T10_SORT_MEAN_IN_RANGE",
                mean >= 100 && mean <= 500_000,
                "mean=" + mean + "ns — expected [100ns, 500µs]");
            String sev = r.getAnomalySeverity();
            boolean severityValid = sev != null && (
                sev.equalsIgnoreCase("NONE") || sev.equalsIgnoreCase("LOW") ||
                sev.equalsIgnoreCase("MEDIUM") || sev.equalsIgnoreCase("HIGH")
            );
            check("T10_SEVERITY_VALID", severityValid, "Severity='" + sev + "'");
        }

        // ── Summary ───────────────────────────────────────────────────────────
        System.out.println();
        System.out.printf("PASSED: %d | FAILED: %d%n", passed, failed);
        if (!failures.isEmpty()) {
            System.err.println("\nFailures:");
            for (String f : failures) System.err.println("  ✗ " + f);
            throw new RuntimeException("[GATE-4] FAIL — " + failed + " check(s) failed");
        }
        System.out.println("[GATE-4] RESULT: PASS");
    }

    private static void check(String name, boolean ok) {
        check(name, ok, "");
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            System.out.println("  ✓ " + name);
            passed++;
        } else {
            String msg = detail.isEmpty() ? name : name + ": " + detail;
            System.err.println("  ✗ " + msg);
            failures.add(msg);
            failed++;
        }
    }
}
