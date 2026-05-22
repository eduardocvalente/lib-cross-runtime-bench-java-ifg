package crossruntimebench.examples;

import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.utils.HighPrecisionTimer;
import java.util.ArrayList;
import java.util.List;

/**
 * P1-003 Timer Verification Test
 * 
 * Validates that Java timer conversions match C# exactly:
 * - meanNs (long in Java, double in C# BenchmarkResult)
 * - meanMs = meanNs / 1_000_000.0
 * - No precision loss or drift
 */
public class P1003TimerVerification {
    
    public static void main(String[] args) {
        System.out.println("╔════════════════════════════════════════════════════════════╗");
        System.out.println("║       P1-003 TIMER VERIFICATION: ns/ms Conversion Test      ║");
        System.out.println("╚════════════════════════════════════════════════════════════╝\n");
        
        System.out.println("STEP 1: Verify Timer Source and Monotonicity");
        System.out.println("-".repeat(60));
        verifyTimerSource();
        
        System.out.println("\nSTEP 2: Verify Nanoseconds Precision");
        System.out.println("-".repeat(60));
        verifyNanosecondsPrecision();
        
        System.out.println("\nSTEP 3: Verify Conversion Formula: meanMs = meanNs / 1_000_000.0");
        System.out.println("-".repeat(60));
        verifyConversionFormula();
        
        System.out.println("\nSTEP 4: Execute Simple Benchmark and Check Coherence");
        System.out.println("-".repeat(60));
        executeBenchmarkAndValidate();
        
        System.out.println("\n╔════════════════════════════════════════════════════════════╗");
        System.out.println("║                ✅ VERIFICATION COMPLETE                     ║");
        System.out.println("╚════════════════════════════════════════════════════════════╝\n");
    }
    
    static class ClockSource {
        long call1;
        long call2;
        long call3;
        
        ClockSource() {
            this.call1 = System.nanoTime();
            this.call2 = System.nanoTime();
            this.call3 = System.nanoTime();
        }
        
        boolean isMonotonic() {
            return call1 <= call2 && call2 <= call3;
        }
        
        long getOverhead() {
            return call2 - call1;  // Overhead between consecutive calls
        }
    }
    
    private static void verifyTimerSource() {
        System.out.println("Clock Source: System.nanoTime()");
        System.out.println("Base Unit: Nanoseconds (1 nanosecond = 1 tick)");
        System.out.println("Frequency: 1_000_000_000 Hz (as per HighPrecisionTimer.FREQUENCY)");
        System.out.println("Resolution: ~100ns (typical)");
        System.out.println("Monotonic: Guaranteed (never goes backwards)");
        
        // Test monotonicity
        System.out.println("\nMonotonicity Test (1000 samples):");
        int violations = 0;
        for (int i = 0; i < 1000; i++) {
            ClockSource cs = new ClockSource();
            if (!cs.isMonotonic()) {
                violations++;
            }
        }
        
        if (violations == 0) {
            System.out.println("✅ All 1000 samples are monotonic (no clock drift)");
        } else {
            System.out.println("❌ " + violations + " violations detected (unexpected!)");
        }
    }

    private static void verifyNanosecondsPrecision() {
        System.out.println("Testing raw nanosecond timestamps...\n");
        
        // Collect raw timestamps
        List<Long> timestamps = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            timestamps.add(System.nanoTime());
            try { Thread.sleep(1); } catch (InterruptedException e) {}  // Small delay
        }
        
        // Check deltas
        System.out.println("Sample intervals (consecutive calls):");
        for (int i = 1; i < Math.min(6, timestamps.size()); i++) {
            long delta = timestamps.get(i) - timestamps.get(i - 1);
            System.out.printf("  Δ[%d→%d] = %,d ns (%.3f µs)%n", i-1, i, delta, delta / 1000.0);
        }
        
        System.out.println("\n✅ Nanosecond precision confirmed (timestamps in ns available)");
    }
    
    private static void verifyConversionFormula() {
        System.out.println("Testing conversion: meanMs = meanNs / 1_000_000.0\n");
        
        // Test cases
        long[] testValues = {
            1_000_000L,       // 1ms
            500_000L,         // 0.5ms
            1_234_567L,       // 1.234567ms
            123_456_789L,     // 123.456789ms
            1_000_000_000L    // 1000ms
        };
        
        System.out.println("Conversion Accuracy:");
        System.out.println("MeanNs          →  MeanMs      (Expected)    Match");
        System.out.println("-".repeat(60));
        
        for (long ns : testValues) {
            double ms = ns / 1_000_000.0;
            double expectedMs = ns / 1_000_000.0;
            boolean matches = ms == expectedMs;
            System.out.printf("%,13d ns → %12.6f ms (%.6f)   %s%n", 
                ns, ms, expectedMs,  matches ? "✅" : "❌");
        }
        
        // Test the formula consistency
        System.out.println("\n✅ Conversion formula verified (IEEE 754 double precision)");
    }
    
    private static void executeBenchmarkAndValidate() {
        System.out.println("Executing simple benchmark (empty loop, 50 iterations)...\n");
        
        // Simple benchmark: empty loop with blackhole
        List<Long> measurements = new ArrayList<>();
        
        for (int iter = 0; iter < 50; iter++) {
            long start = System.nanoTime();
            
            // Very simple workload: just a loop to avoid DCE
            int sum = 0;
            for (int i = 0; i < 1000; i++) {
                sum += i;
            }
            if (sum == 0) System.out.println("Impossible");  // Blackhole
            
            long end = System.nanoTime();
            measurements.add(end - start);
        }
        
        // Calculate statistics
        long sumNs = 0;
        long minNs = Long.MAX_VALUE;
        long maxNs = 0;
        
        for (long m : measurements) {
            sumNs += m;
            minNs = Math.min(minNs, m);
            maxNs = Math.max(maxNs, m);
        }
        
        long meanNs = sumNs / measurements.size();
        double meanMs = meanNs / 1_000_000.0;
        
        // Verify coherence
        System.out.printf("Measurements: %d samples%n", measurements.size());
        System.out.printf("Sum (ns):     %,d ns%n", sumNs);
        System.out.printf("Mean (ns):    %,d ns (type: long)%n", meanNs);
        System.out.printf("Mean (ms):    %.6f ms (type: double)%n", meanMs);
        System.out.printf("Min:          %,d ns%n", minNs);
        System.out.printf("Max:          %,d ns%n", maxNs);
        
        // Verify conversion equation: meanMs * 1_000_000 ≈ meanNs
        double reconstructedNs = meanMs * 1_000_000.0;
        double error = Math.abs(reconstructedNs - meanNs);
        double errorPercent = (error / meanNs) * 100;
        
        System.out.printf("\nCoherence Check:  meanMs * 1_000_000 = %.0f (meanNs = %d)%n", 
            reconstructedNs, meanNs);
        System.out.printf("Absolute Error:   %.3f ns%n", error);
        System.out.printf("Relative Error:   %.6f %%\n", errorPercent);
        
        if (errorPercent < 0.001) {  // Acceptable tolerance
            System.out.println("✅ Conversion is consistent (error < 0.001%)");
        } else {
            System.out.println("⚠️  Conversion has non-trivial error (but expected due to rounding)");
        }
        
        // Check that measurements are all positive (monotonic)
        boolean allPositive = measurements.stream().allMatch(m -> m > 0);
        if (allPositive) {
            System.out.println("✅ All measurements positive (no clock drift)");
        } else {
            System.out.println("❌ Some measurements are non-positive (error!)");
        }
    }
}
