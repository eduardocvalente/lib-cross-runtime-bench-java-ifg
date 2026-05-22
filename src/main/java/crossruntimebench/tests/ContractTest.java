package crossruntimebench.tests;

import crossruntimebench.Benchmark;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.config.BenchmarkConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * GATE-3 — Contract Test (Java)
 *
 * Anti-regression schema contract: runs a minimal real benchmark and validates all fields.
 * Rules:
 *   - All checks must PASS. Any failure throws an exception → test suite marks FAIL.
 *   - No silent skips.
 *   - ajv equivalent: checked via structural assertions.
 */
public class ContractTest {

    private static final BenchmarkConfig CONTRACT_CONFIG = new BenchmarkConfig.Builder()
        .withWarmupIterations(5)
        .withAdaptiveWarmup(false)
        .withMeasurementIterations(10)
        .withForks(1)
        .withForceGc(true)
        .withOutlierFilter(BenchmarkConfig.OutlierFilter.IQR)
        .withGcWaitTimeMs(50)
        .build();

    private static int passed = 0;
    private static int failed = 0;
    private static final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        run();
    }

    public static void run() {
        System.out.println("=== GATE-3 Contract Test — Java ===\n");

        // ── 1. Run a minimal real benchmark ──────────────────────────────────
        System.out.println("Running minimal benchmark (Sort-100)...");
        BenchmarkResult result = Benchmark.Run(() -> {
            int[] arr = new int[100];
            for (int i = 0; i < 100; i++) arr[i] = (i * 1103515245 + 12345) & 0x7fffffff;
            Arrays.sort(arr);
        }, CONTRACT_CONFIG);

        // ── 2. Required fields present ────────────────────────────────────────
        System.out.println("\n--- Required Fields ---");
        check("MEAN_NS_DEFINED",          result.getMeanNs() != 0.0);
        check("MEDIAN_NS_DEFINED",        result.getMedianNs() != 0.0);
        check("STDDEV_NS_NON_NEGATIVE",   result.getStdDevNs() >= 0.0);
        check("CV_PERCENT_NON_NEGATIVE",  result.getCvPercent() >= 0.0);
        check("SAMPLE_COUNT_POSITIVE",    result.getSampleCount() > 0);
        check("CI_LOWER_DEFINED",         result.getConfidenceIntervalLowerNs() != 0,
                                          "ciLower=" + result.getConfidenceIntervalLowerNs());
        check("CI_UPPER_DEFINED",         result.getConfidenceIntervalUpperNs() != 0,
                                          "ciUpper=" + result.getConfidenceIntervalUpperNs());
        check("DRIFT_TYPE_DEFINED",       result.getDriftType() != null && !result.getDriftType().isEmpty());
        check("ANOMALY_SEVERITY_DEFINED", result.getAnomalySeverity() != null && !result.getAnomalySeverity().isEmpty());

        // ── 3. Type / NaN checks ─────────────────────────────────────────────
        System.out.println("\n--- NaN/Infinity Checks ---");
        check("MEAN_NOT_NAN",         !Double.isNaN(result.getMeanNs()),      "MeanNs=NaN");
        check("MEAN_NOT_INF",         !Double.isInfinite(result.getMeanNs()), "MeanNs=Inf");
        check("STDDEV_NOT_NAN",       !Double.isNaN(result.getStdDevNs()));
        check("STDDEV_NOT_INF",       !Double.isInfinite(result.getStdDevNs()));
        check("CV_NOT_NAN",           !Double.isNaN(result.getCvPercent()));
        check("CV_NOT_INF",           !Double.isInfinite(result.getCvPercent()));
        double ciLower = (double) result.getConfidenceIntervalLowerNs();
        double ciUpper = (double) result.getConfidenceIntervalUpperNs();
        check("CI_LOWER_NOT_NAN",     !Double.isNaN(ciLower));
        check("CI_LOWER_NOT_INF",     !Double.isInfinite(ciLower));
        check("CI_UPPER_NOT_NAN",     !Double.isNaN(ciUpper));
        check("CI_UPPER_NOT_INF",     !Double.isInfinite(ciUpper));

        // ── 4. Statistical invariants ─────────────────────────────────────────
        System.out.println("\n--- Statistical Invariants ---");
        check("MEAN_POSITIVE",        result.getMeanNs() > 0,
                                      "mean=" + result.getMeanNs());
        check("STDDEV_NON_NEGATIVE",  result.getStdDevNs() >= 0,
                                      "stddev=" + result.getStdDevNs());
        check("SAMPLE_COUNT_GTE_1",   result.getSampleCount() >= 1,
                                      "n=" + result.getSampleCount());
        check("CI_LOWER_LTE_MEAN",    ciLower <= result.getMeanNs(),
                                      "lower=" + ciLower + ", mean=" + result.getMeanNs());
        check("CI_UPPER_GTE_MEAN",    ciUpper >= result.getMeanNs(),
                                      "upper=" + ciUpper + ", mean=" + result.getMeanNs());
        check("CI_LOWER_LT_UPPER",    ciLower < ciUpper,
                                      "lower=" + ciLower + " >= upper=" + ciUpper);
        check("FILTERED_OUTLIERS_NON_NEG", result.getFilteredOutliers() >= 0);

        // ── 5. AllMeasurements array (anti-regression) ────────────────────────
        System.out.println("\n--- AllMeasurements (anti-regression) ---");
        long[] samples = result.getAllMeasurements();
        check("ALL_MEASUREMENTS_NOT_NULL",  samples != null,
                                            "getAllMeasurements() returned null (regression)");
        if (samples != null) {
            check("ALL_MEASUREMENTS_NON_EMPTY",  samples.length > 0,
                                                "length=" + samples.length);
            boolean allPositive = true;
            for (long v : samples) { if (v <= 0) { allPositive = false; break; } }
            check("ALL_MEASUREMENTS_POSITIVE", allPositive, "some sample <= 0");
        }

        // ── 6. AnomalyAnalysis contract ───────────────────────────────────────
        System.out.println("\n--- AnomalyAnalysis Fields ---");
        check("DRIFT_TYPE_NOT_EMPTY", result.getDriftType() != null && !result.getDriftType().isEmpty());

        String severity = result.getAnomalySeverity();
        boolean severityValid = severity != null && (
            severity.equalsIgnoreCase("None") ||
            severity.equalsIgnoreCase("Low")  ||
            severity.equalsIgnoreCase("Medium") ||
            severity.equalsIgnoreCase("High")
        );
        check("ANOMALY_SEVERITY_VALID", severityValid, "got: '" + severity + "'");

        // ── 7. HardwareCounters field present (BY DESIGN: JVM stub allowed) ──
        System.out.println("\n--- HardwareCounters ---");
        // getHardwareCounters() may return a stub with isAvailable=false — that's acceptable.
        // What's NOT acceptable: null field meaning the export omits it entirely.
        // We test this at the JSON output level in the release lock auditor.
        // Here we confirm the model has the method callable without NPE.
        boolean hcCallable;
        try {
            var hc = result.getHardwareCounters(); // may be null stub — that's OK
            hcCallable = true;
        } catch (Exception e) {
            hcCallable = false;
        }
        check("HARDWARE_COUNTERS_CALLABLE", hcCallable, "getHardwareCounters() threw exception");

        // ── Summary ───────────────────────────────────────────────────────────
        System.out.println("\n--- Summary ---");
        System.out.printf("PASSED: %d | FAILED: %d%n", passed, failed);
        if (!failures.isEmpty()) {
            System.err.println("\nFailures:");
            for (String f : failures) System.err.println("  ✗ " + f);
            throw new RuntimeException("[CONTRACT-TEST] FAIL — " + failed + " check(s) failed");
        }
        System.out.println("[CONTRACT-TEST] RESULT: PASS");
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
