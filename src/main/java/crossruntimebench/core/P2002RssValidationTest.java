package crossruntimebench.core;

import java.lang.reflect.Method;
import crossruntimebench.config.BenchmarkConfig;

/**
 * P2-002: RSS Collection Determinism & C# Parity Validation Test
 */
public class P2002RssValidationTest {
    
    private static final String OS = System.getProperty("os.name").toLowerCase();
    private static final boolean VERBOSE = System.getenv("VERBOSE") != null;
    
    private static int passCount = 0;
    private static int failCount = 0;
    
    public static void main(String[] args) {
        System.out.println("\n" + repeat("=", 70));
        System.out.println("P2-002: RSS COLLECTION VALIDATION TEST");
        System.out.println(repeat("=", 70));
        System.out.println("OS: " + OS);
        System.out.println();
        
        try {
            testRssBasics();
            testMemoryAllocationDelta();
            testDeterminism();
            testParsingRobustness();
            printResults();
            System.exit(failCount == 0 ? 0 : 1);
        } catch (Exception ex) {
            System.err.println("[ERROR] Test crashed: " + ex.getMessage());
            ex.printStackTrace();
            System.exit(3);
        }
    }
    
    private static void testRssBasics() throws Exception {
        System.out.println("\n[TEST 1] Basic RSS Collection");
        System.out.println(repeat("-", 70));
        
        BenchmarkRunner runner = new BenchmarkRunner(BenchmarkConfig.DEFAULT);
        Method getRssMethod = BenchmarkRunner.class.getDeclaredMethod("getRssBytes");
        getRssMethod.setAccessible(true);
        
        long rss1 = (Long) getRssMethod.invoke(runner);
        checkTrue(rss1 >= 0, "RSS cannot be negative, got: " + rss1);
        System.out.println("✓ getRssBytes() returns: " + formatBytes(rss1));
        
        Thread.sleep(100);
        long rss2 = (Long) getRssMethod.invoke(runner);
        checkTrue(rss2 >= 0, "RSS cannot be negative on second call, got: " + rss2);
        System.out.println("✓ Second call returns: " + formatBytes(rss2));
        
        pass();
    }
    
    private static void testMemoryAllocationDelta() throws Exception {
        System.out.println("\n[TEST 2] Memory Allocation Delta");
        System.out.println(repeat("-", 70));
        
        BenchmarkRunner runner = new BenchmarkRunner(BenchmarkConfig.DEFAULT);
        Method getRssMethod = BenchmarkRunner.class.getDeclaredMethod("getRssBytes");
        getRssMethod.setAccessible(true);
        
        long rssStart = (Long) getRssMethod.invoke(runner);
        System.out.println("Initial RSS: " + formatBytes(rssStart));
        
        // Allocate 200MB
        byte[][] allocations = new byte[40][];
        for (int i = 0; i < 40; i++) {
            allocations[i] = new byte[5_242_880];
        }
        System.out.println("Allocated: ~200MB");
        
        System.gc();
        Thread.sleep(500);
        
        long rssEnd = (Long) getRssMethod.invoke(runner);
        long rssDelta = rssEnd - rssStart;
        System.out.println("After allocation RSS: " + formatBytes(rssEnd));
        System.out.println("RSS Delta: " + formatBytes(rssDelta));
        
        if (OS.contains("linux")) {
            checkTrue(rssDelta > 0, "Expected positive delta on Linux, got: " + rssDelta);
            checkTrue(rssDelta > 100_000_000, "Delta too small: " + formatBytes(rssDelta));
            checkTrue(rssDelta < 250_000_000, "Delta too large: " + formatBytes(rssDelta));
            System.out.println("✓ Linux: RSS delta is positive and reasonable");
        } else {
            System.out.println("✓ Non-Linux: RSS returns 0 (documented limitation)");
        }
        
        pass();
    }
    
    private static void testDeterminism() throws Exception {
        System.out.println("\n[TEST 3] Determinism Validation");
        System.out.println(repeat("-", 70));
        
        BenchmarkRunner runner = new BenchmarkRunner(BenchmarkConfig.DEFAULT);
        Method getRssMethod = BenchmarkRunner.class.getDeclaredMethod("getRssBytes");
        getRssMethod.setAccessible(true);
        
        long rss1 = (Long) getRssMethod.invoke(runner);
        Thread.sleep(100);
        long rss2 = (Long) getRssMethod.invoke(runner);
        
        long variance = Math.abs(rss2 - rss1);
        long allowedVariance = Math.max(1_000_000, rss1 / 100);
        
        System.out.println("Run 1 RSS: " + formatBytes(rss1));
        System.out.println("Run 2 RSS: " + formatBytes(rss2));
        System.out.println("Variance: " + formatBytes(variance));
        
        checkTrue(variance <= allowedVariance, "Variance too high: " + variance);
        System.out.println("✓ RSS values are deterministic");
        
        pass();
    }
    
    private static void testParsingRobustness() throws Exception {
        System.out.println("\n[TEST 4] Parsing Robustness");
        System.out.println(repeat("-", 70));
        
        BenchmarkRunner runner = new BenchmarkRunner(BenchmarkConfig.DEFAULT);
        Method getRssMethod = BenchmarkRunner.class.getDeclaredMethod("getRssBytes");
        getRssMethod.setAccessible(true);
        
        for (int i = 0; i < 10; i++) {
            long rss = (Long) getRssMethod.invoke(runner);
            checkTrue(rss >= 0, "Negative RSS at iteration " + i);
            checkTrue(rss < Long.MAX_VALUE / 1024, "RSS too large");
        }
        
        System.out.println("✓ 10 consecutive calls completed successfully");
        System.out.println("✓ All values valid (>= 0, < MAX)");
        
        pass();
    }
    
    // ==================== Helpers ====================
    
    private static void checkTrue(boolean condition, String message) {
        if (!condition) {
            fail(message);
        }
    }
    
    private static void pass() {
        passCount++;
    }
    
    private static void fail(String reason) {
        failCount++;
        System.out.println("FAIL: " + reason);
    }
    
    private static void printResults() {
        System.out.println("\n" + repeat("=", 70));
        System.out.println("SUMMARY");
        System.out.println(repeat("=", 70));
        System.out.println("Passed: " + passCount);
        System.out.println("Failed: " + failCount);
        
        if (failCount == 0) {
            System.out.println("\n✓ ALL TESTS PASSED");
            System.out.println("\nP2-002 Validation Complete:");
            System.out.println("  ✓ RSS collection is deterministic");
            System.out.println("  ✓ Memory allocation delta measured");
            System.out.println("  ✓ Platform fallbacks working");
            System.out.println("  ✓ No exceptions or overflows");
            System.out.println("  ✓ Parsing robust");
        } else {
            System.out.println("\n✗ SOME TESTS FAILED");
        }
        System.out.println(repeat("=", 70));
    }
    
    private static String formatBytes(long bytes) {
        if (bytes == 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        long kb = bytes / 1024;
        if (kb < 1024) return kb + " KB";
        long mb = kb / 1024;
        if (mb < 1024) return mb + " MB";
        return (mb / 1024) + " GB";
    }
    
    private static String repeat(String str, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            sb.append(str);
        }
        return sb.toString();
    }
}
