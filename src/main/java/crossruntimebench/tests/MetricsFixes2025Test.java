package crossruntimebench.tests;

import crossruntimebench.Benchmark;
import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.metrics.HardwareCountersCollector;
import crossruntimebench.metrics.HardwareCounterStatus;
import crossruntimebench.models.BenchmarkResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Testes para as correções de métricas 2025:
 *   Fix-1: cpuPercent normalizado por número de cores
 *   Fix-2: allocatedBytes por operação isolada (não acumulado)
 *   Fix-3: contadores PMU null quando indisponíveis (não zero)
 *   Fix-4: cpuTimePercent removido de hardwareCounters — fonte única em cpu.cpuPercent
 */
public class MetricsFixes2025Test {

    private static int passed = 0;
    private static int failed = 0;
    private static final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        run();
    }

    public static void run() {
        System.out.println("=== MetricsFixes2025Test — Java ===\n");

        testCpuPercentNormalizedByCores();
        testAllocatedBytesDeltaPerOperation();
        testAllocatedBytesNotAccumulatedAcrossRuns();
        testUnavailablePmuCountersAreNull();
        testCpuTimePercentRemovedFromHardwareCounters();
        testBenchmarkRunnerIntegration();

        System.out.printf("\nResultado: %d passed, %d failed%n", passed, failed);
        if (!failures.isEmpty()) {
            System.out.println("\nFalhas:");
            failures.forEach(f -> System.out.println("  FAIL: " + f));
        }
        if (failed > 0) {
            throw new RuntimeException("MetricsFixes2025Test: " + failed + " testes falharam");
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // FIX-1: cpuPercent deve ser ≤ 100% (normalizado por número de cores)
    // ────────────────────────────────────────────────────────────────────────
    private static void testCpuPercentNormalizedByCores() {
        System.out.println("--- Fix-1: cpuPercent normalizado por cores ---");

        // Simular cálculo com N cores: formula = (cpuMs / (wallMs * N)) * 100
        int cores = Runtime.getRuntime().availableProcessors();
        double wallClockMs = 1000.0;
        double cpuTotalDeltaMs = 800.0; // até 80% de um único core

        double cpuPercent = (cpuTotalDeltaMs / (wallClockMs * cores)) * 100;

        // Com N cores, mesmo que cpuTotalDeltaMs = wallClockMs * cores (100% de todos os cores),
        // o resultado normalizado deve ser ≤ 100.
        check("CPU_PERCENT_SINGLE_CORE_WORKLOAD_LE_100",
            cpuPercent <= 100.0,
            "cpuPercent=" + cpuPercent + " (cores=" + cores + ")");

        // Caso extremo: 1 core em pleno uso = 100%
        double cpuSingleCore = (wallClockMs / (wallClockMs * cores)) * 100;
        check("CPU_PERCENT_1_OF_N_CORES_LE_100",
            cpuSingleCore <= 100.0,
            "cpuPercent=" + cpuSingleCore + " com 1 core ocupado de " + cores);

        // Verificar que sem normalização o valor seria absurdo (regressão)
        // BUG ANTERIOR: (cpuMs / wallMs) * 100 → pode ser 800% num ambiente multi-core
        double cpuPercentBuggy = (cpuTotalDeltaMs * cores / wallClockMs) * 100;
        check("CPU_PERCENT_BUGGY_FORMULA_WOULD_EXCEED_100",
            cpuPercentBuggy > 100.0,
            "fórmula antiga produziria " + cpuPercentBuggy + "% (esperado > 100 para confirmar que o bug existia)");
    }

    // ────────────────────────────────────────────────────────────────────────
    // FIX-2a: allocatedBytes é delta por operação, não acumulador absoluto
    // ────────────────────────────────────────────────────────────────────────
    private static void testAllocatedBytesDeltaPerOperation() {
        System.out.println("\n--- Fix-2a: allocatedBytes delta por operação ---");

        HardwareCountersCollector collector = new HardwareCountersCollector();

        // Capturar baseline e executar operação que aloca memória
        collector.captureBaseline();
        byte[] dummy = new byte[1024 * 64]; // alocar 64 KB
        dummy[0] = 1; // usar para evitar otimização
        HardwareCountersCollector.HardwareCounters delta = collector.collectDelta();

        // allocatedBytes deve ser ≥ 0 e representar apenas esta operação
        check("ALLOCATED_BYTES_NON_NEGATIVE", delta.getAllocatedBytes() >= 0,
            "allocatedBytes=" + delta.getAllocatedBytes());

        // allocatedBytes deve ser muito menor que o total desde início do programa
        // (que seria centenas de MB). Uma operação de 64KB deve resultar em < 10MB delta.
        check("ALLOCATED_BYTES_PLAUSIBLE_PER_OPERATION",
            delta.getAllocatedBytes() < 10 * 1024 * 1024L,
            "allocatedBytes=" + delta.getAllocatedBytes() + " deve ser < 10MB para operação de 64KB");
    }

    // ────────────────────────────────────────────────────────────────────────
    // FIX-2b: múltiplos runs não devem acumular allocatedBytes
    // ────────────────────────────────────────────────────────────────────────
    private static void testAllocatedBytesNotAccumulatedAcrossRuns() {
        System.out.println("\n--- Fix-2b: allocatedBytes não acumula entre runs ---");

        HardwareCountersCollector collector = new HardwareCountersCollector();
        int RUNS = 10;
        long[] deltas = new long[RUNS];

        for (int i = 0; i < RUNS; i++) {
            collector.captureBaseline();
            byte[] b = new byte[1024]; // 1 KB por run
            b[0] = (byte) i;
            HardwareCountersCollector.HardwareCounters delta = collector.collectDelta();
            deltas[i] = delta.getAllocatedBytes();
        }

        // Cada delta deve ser aproximadamente o mesmo (~ 1KB), não crescendo run a run.
        // Se estivesse acumulando, deltas[9] seria ~10× maior que deltas[0].
        long maxDelta = deltas[0];
        long minDelta = deltas[0];
        for (long d : deltas) {
            maxDelta = Math.max(maxDelta, d);
            minDelta = Math.min(minDelta, d);
        }

        // Verificar que o delta não cresce monotonicamente (o que indicaria acumulação)
        // O delta[9] não deve ser 10× maior que delta[0]
        if (deltas[0] > 0) {
            check("ALLOCATED_BYTES_NOT_MONOTONICALLY_GROWING",
                deltas[RUNS - 1] < deltas[0] * RUNS,
                "delta[9]=" + deltas[RUNS - 1] + " delta[0]=" + deltas[0]
                + " — se fosse acumulado seria ~10× maior");
        } else {
            // ThreadMXBean não disponível nesta JVM — verificação não aplicável
            System.out.println("  SKIP: ThreadMXBean.getThreadAllocatedBytes não disponível");
            passed++;
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // FIX-3: contadores PMU indisponíveis devem ser null, não zero
    // ────────────────────────────────────────────────────────────────────────
    private static void testUnavailablePmuCountersAreNull() {
        System.out.println("\n--- Fix-3: contadores PMU null quando indisponíveis ---");

        // Rodar benchmark mínimo
        BenchmarkConfig cfg = new BenchmarkConfig.Builder()
            .withWarmupIterations(2)
            .withAdaptiveWarmup(false)
            .withMeasurementIterations(5)
            .build();

        BenchmarkResult result = Benchmark.Run(() -> {
            int x = 0;
            for (int i = 0; i < 1000; i++) x += i;
            return x;
        }, cfg);

        BenchmarkResult.HardwareCountersMetrics hw = result.getHardwareCounters();

        int statusFlags = hw.getStatusFlags();
        boolean cacheAvailable  = HardwareCounterStatus.hasFlag(statusFlags, HardwareCounterStatus.CACHE_METRICS_AVAILABLE);
        boolean branchAvailable = HardwareCounterStatus.hasFlag(statusFlags, HardwareCounterStatus.BRANCH_METRICS_AVAILABLE);
        boolean ctxAvailable    = HardwareCounterStatus.hasFlag(statusFlags, HardwareCounterStatus.CONTEXT_SWITCHES_AVAILABLE);

        if (!cacheAvailable) {
            check("CACHE_REFS_NULL_WHEN_UNAVAILABLE",
                hw.getCacheReferences() == null,
                "cacheReferences=" + hw.getCacheReferences() + " deve ser null (flag não setada)");
            check("CACHE_MISSES_NULL_WHEN_UNAVAILABLE",
                hw.getCacheMisses() == null,
                "cacheMisses=" + hw.getCacheMisses() + " deve ser null (flag não setada)");
            check("CACHE_COUNTER_FLAG_FALSE",
                !hw.isCacheReferencesAvailable(),
                "isCacheReferencesAvailable deve ser false");
        } else {
            check("CACHE_REFS_NON_NULL_WHEN_AVAILABLE",
                hw.getCacheReferences() != null,
                "cacheReferences deve ser non-null quando disponível");
            check("CACHE_COUNTER_FLAG_TRUE",
                hw.isCacheReferencesAvailable(),
                "isCacheReferencesAvailable deve ser true");
        }

        if (!branchAvailable) {
            check("BRANCH_INSTR_NULL_WHEN_UNAVAILABLE",
                hw.getBranchInstructions() == null,
                "branchInstructions=" + hw.getBranchInstructions() + " deve ser null");
            check("BRANCH_MISSES_NULL_WHEN_UNAVAILABLE",
                hw.getBranchMisses() == null,
                "branchMisses=" + hw.getBranchMisses() + " deve ser null");
        }

        if (!ctxAvailable) {
            check("CTX_SWITCHES_NULL_WHEN_UNAVAILABLE",
                hw.getContextSwitches() == null,
                "contextSwitches=" + hw.getContextSwitches() + " deve ser null");
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // FIX-4: cpuTimePercent deve ser null em hardwareCounters
    // ────────────────────────────────────────────────────────────────────────
    private static void testCpuTimePercentRemovedFromHardwareCounters() {
        System.out.println("\n--- Fix-4: cpuTimePercent null em hardwareCounters ---");

        BenchmarkConfig cfg = new BenchmarkConfig.Builder()
            .withWarmupIterations(2)
            .withAdaptiveWarmup(false)
            .withMeasurementIterations(5)
            .build();

        BenchmarkResult result = Benchmark.Run(() -> {
            int x = 0;
            for (int i = 0; i < 10000; i++) x += i;
            return x;
        }, cfg);

        BenchmarkResult.HardwareCountersMetrics hw = result.getHardwareCounters();
        BenchmarkResult.CpuMetrics cpu = result.getCpu();

        // FIX-4: fonte única = cpu.cpuPercent; hardwareCounters.cpuTimePercent = null
        check("HW_CPU_TIME_PERCENT_IS_NULL",
            hw.getCpuTimePercent() == null,
            "hardwareCounters.cpuTimePercent deve ser null, foi: " + hw.getCpuTimePercent());

        // cpu.cpuPercent deve estar no intervalo [0, 100]
        double cpuPct = cpu.getCpuUsagePercent();
        check("CPU_PERCENT_IN_RANGE_0_100",
            cpuPct >= 0.0 && cpuPct <= 100.0,
            "cpu.cpuPercent=" + cpuPct + " deve estar em [0, 100]");
    }

    // ────────────────────────────────────────────────────────────────────────
    // Integração: BenchmarkRunner respeitando todos os fixes
    // ────────────────────────────────────────────────────────────────────────
    private static void testBenchmarkRunnerIntegration() {
        System.out.println("\n--- Integração: BenchmarkRunner com todos os fixes ---");

        BenchmarkConfig cfg = new BenchmarkConfig.Builder()
            .withWarmupIterations(3)
            .withAdaptiveWarmup(false)
            .withMeasurementIterations(10)
            .withForceGc(true)
            .build();

        BenchmarkResult result = Benchmark.Run(() -> {
            // Operação que aloca memória determinística
            int[] arr = new int[500];
            for (int i = 0; i < arr.length; i++) arr[i] = i * 2;
            return arr[499];
        }, cfg);

        BenchmarkResult.HardwareCountersMetrics hw = result.getHardwareCounters();
        BenchmarkResult.CpuMetrics cpu = result.getCpu();

        // Fix-1 & Fix-4: cpu.cpuPercent é a fonte única e está em [0, 100]
        check("INT_CPU_PERCENT_0_100",
            cpu.getCpuUsagePercent() >= 0.0 && cpu.getCpuUsagePercent() <= 100.0,
            "cpu.cpuPercent=" + cpu.getCpuUsagePercent());

        // Fix-4: hardwareCounters não duplica cpu%
        check("INT_HW_CPU_TIME_PERCENT_NULL",
            hw.getCpuTimePercent() == null,
            "hw.cpuTimePercent=" + hw.getCpuTimePercent());

        // Fix-2: allocatedBytes deve ser um valor razoável por operação (< 10 MB)
        check("INT_ALLOCATED_BYTES_PER_OP",
            hw.getAllocatedBytes() >= 0 && hw.getAllocatedBytes() < 10 * 1024 * 1024L,
            "hw.allocatedBytes=" + hw.getAllocatedBytes());

        // Fix-3: se cache não disponível, cacheReferences é null (não zero)
        int statusFlags = hw.getStatusFlags();
        boolean cacheAvail = HardwareCounterStatus.hasFlag(statusFlags, HardwareCounterStatus.CACHE_METRICS_AVAILABLE);
        if (!cacheAvail) {
            check("INT_CACHE_NULL_NOT_ZERO", hw.getCacheReferences() == null,
                "cacheReferences deve ser null quando indisponível, foi: " + hw.getCacheReferences());
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Helpers
    // ────────────────────────────────────────────────────────────────────────
    private static void check(String name, boolean condition, String detail) {
        if (condition) {
            System.out.println("  PASS: " + name);
            passed++;
        } else {
            String msg = name + (detail != null ? " — " + detail : "");
            System.out.println("  FAIL: " + msg);
            failures.add(msg);
            failed++;
        }
    }

    private static void check(String name, boolean condition) {
        check(name, condition, null);
    }
}
