package crossruntimebench.tests;

import java.util.ArrayList;
import java.util.List;

/**
 * Test runner for all Stage 5 + Stage 6 tests.
 * Single command entry point for CI.
 * 
 * Usage: mvn exec:java -Dexec.mainClass=crossruntimebench.tests.RunAllTests
 */
public class RunAllTests {
    
    public static void main(String[] args) {
        System.out.println("=".repeat(60));
        System.out.println("Java CrossRuntimeBench - Stage 5 + Stage 6 Test Suite");
        System.out.println("=".repeat(60));
        
        List<TestResult> results = new ArrayList<>();
        
        // Test Suite 1: Matrix A - Statistics Parity
        results.add(runTestSuite("Matrix A (Statistics)", () -> {
            MatrixAStats.main(new String[]{});
        }));
        
        // Test Suite 2: Matrix C - Interop
        results.add(runTestSuite("Matrix C (Interop)", () -> {
            MatrixCInterop.main(new String[]{});
        }));

        // Test Suite 3: GATE-1.5 – Stress Bench + Deterministic Math
        results.add(runTestSuite("Stress+Deterministic (GATE-1.5)", () -> {
            StressBench.run();
        }));

        // Test Suite 4: GATE-3 – Contract Test (anti-regression schema)
        results.add(runTestSuite("GATE-3 Contract Test", () -> {
            ContractTest.run();
        }));

        // Test Suite 5: GATE-4 – Aggressive Test Suite
        results.add(runTestSuite("GATE-4 Aggressive Tests", () -> {
            AggressiveTest.run();
        }));

        // Test Suite 6: MetricsFixes2025 – Fix-1..4 unit tests
        results.add(runTestSuite("MetricsFixes2025", () -> {
            MetricsFixes2025Test.run();
        }));
        
        // Summary
        System.out.println();
        System.out.println("=".repeat(60));
        System.out.println("FINAL SUMMARY");
        System.out.println("=".repeat(60));
        
        int passed = 0;
        int failed = 0;
        
        for (TestResult result : results) {
            String status = result.success ? "✅ PASS" : "❌ FAIL";
            System.out.printf("%-30s %s%n", result.name, status);
            if (result.success) passed++;
            else failed++;
        }
        
        System.out.println("-".repeat(60));
        System.out.printf("TOTAL: %d PASSED, %d FAILED%n", passed, failed);
        System.out.println("=".repeat(60));
        
        if (failed > 0) {
            System.out.println("❌ SOME TESTS FAILED!");
            System.exit(1);
        } else {
            System.out.println("✅ ALL TESTS PASSED!");
            System.exit(0);
        }
    }
    
    private static TestResult runTestSuite(String name, Runnable test) {
        System.out.println();
        System.out.println("-".repeat(60));
        System.out.println("Running: " + name);
        System.out.println("-".repeat(60));
        
        try {
            test.run();
            return new TestResult(name, true);
        } catch (Exception e) {
            System.err.println("ERROR in " + name + ": " + e.getMessage());
            e.printStackTrace();
            return new TestResult(name, false);
        }
    }
    
    private static class TestResult {
        final String name;
        final boolean success;
        
        TestResult(String name, boolean success) {
            this.name = name;
            this.success = success;
        }
    }
}
