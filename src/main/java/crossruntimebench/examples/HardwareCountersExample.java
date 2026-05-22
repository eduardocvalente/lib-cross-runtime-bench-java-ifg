package crossruntimebench.examples;

import crossruntimebench.metrics.HardwareCountersCollector;
import crossruntimebench.metrics.HardwareCountersCollector.HardwareCounters;
import crossruntimebench.metrics.SystemMetricsCollector;

/**
 * Exemplo de uso do HardwareCountersCollector.
 * 
 * Verifica conformidade com o manual técnico (tcc1.pdf/tcc2.pdf):
 * - Eventos PMU: cycles, instructions, cache-references/misses, branch-instructions/misses
 * - Métricas derivadas: IPC, CPI, Cache Hit Rate, Branch Accuracy
 * - Coleta delta para medição precisa durante benchmark
 * 
 * Equivalente ao HardwareCountersExample.cs do projeto C#.
 */
public class HardwareCountersExample {

    public static void main(String[] args) {
        System.out.println("=".repeat(70));
        System.out.println("  Hardware Counters Example - Conformidade com Manual Técnico");
        System.out.println("=".repeat(70));
        System.out.println();

        testBasicCollection();
        testDeltaCollection();
        testSystemMetricsIntegration();
        testRunWithCollection();
        
        System.out.println("\n" + "=".repeat(70));
        System.out.println("  Todos os exemplos executados!");
        System.out.println("=".repeat(70));
    }

    /**
     * Exemplo 1: Coleta básica de contadores
     */
    public static void testBasicCollection() {
        System.out.println("--- Exemplo 1: Coleta Básica ---");
        
        HardwareCountersCollector collector = new HardwareCountersCollector();
        
        System.out.println("Plataforma disponível: " + collector.isPlatformAvailable());
        
        HardwareCounters counters = collector.collect();
        
        System.out.println("Contadores disponíveis: " + counters.isAvailable());
        System.out.println("  CPU Time (raw): " + counters.getCpuTimeNanos() + " ns");
        System.out.println("  User Time (raw): " + counters.getUserTimeNanos() + " ns");
        System.out.println("  Allocated Bytes: " + counters.getAllocatedBytes());
        System.out.println(counters.toString());
        System.out.println();
        
        collector.close();
    }

    /**
     * Exemplo 2: Coleta delta (baseline -> work -> delta)
     */
    public static void testDeltaCollection() {
        System.out.println("--- Exemplo 2: Coleta Delta ---");
        
        HardwareCountersCollector collector = new HardwareCountersCollector();
        
        // Coleta inicial para ver valores
        HardwareCounters before = collector.collect();
        System.out.println("Antes do baseline - CPU Time: " + before.getCpuTimeNanos() + " ns");
        
        // Capturar baseline
        collector.captureBaseline();
        System.out.println("Baseline capturado");
        
        // Executar trabalho
        long sum = 0;
        for (int i = 0; i < 10_000_000; i++) {
            sum += i * i;
        }
        System.out.println("Trabalho executado (sum = " + sum + ")");
        
        // Coleta após trabalho para ver valores
        HardwareCounters after = collector.collect();
        System.out.println("Após trabalho - CPU Time: " + after.getCpuTimeNanos() + " ns");
        System.out.println("Diferença manual: " + (after.getCpuTimeNanos() - before.getCpuTimeNanos()) + " ns");
        
        // Coletar delta (usando método da biblioteca)
        collector.captureBaseline(); // Recapturar para medir o próximo trabalho
        
        // Mais trabalho
        long sum2 = 0;
        for (int i = 0; i < 10_000_000; i++) {
            sum2 += i * i;
        }
        
        HardwareCounters delta = collector.collectDelta();
        
        System.out.println("Delta coletado:");
        System.out.println("  CPU Time: " + String.format("%.2f ms", delta.getCpuTimeMs()));
        System.out.println("  User Time: " + String.format("%.2f ms", delta.getUserTimeMs()));
        
        if (delta.getCycles() > 0) {
            System.out.println("  Cycles: " + formatNumber(delta.getCycles()));
        }
        if (delta.getInstructions() > 0) {
            System.out.println("  Instructions: " + formatNumber(delta.getInstructions()));
            System.out.println("  IPC: " + String.format("%.2f", delta.getInstructionsPerCycle()));
        }
        if (delta.getCacheReferences() > 0) {
            System.out.println("  Cache Miss Rate: " + String.format("%.2f%%", delta.getCacheMissRate() * 100));
        }
        if (delta.getBranchInstructions() > 0) {
            System.out.println("  Branch Mispred Rate: " + String.format("%.2f%%", delta.getBranchMispredictionRate() * 100));
        }
        if (delta.getAllocatedBytes() > 0) {
            System.out.println("  Allocated: " + String.format("%.2f MB", delta.getAllocatedMB()));
        }
        
        System.out.println();
        collector.close();
    }

    /**
     * Exemplo 3: Integração com SystemMetricsCollector
     */
    public static void testSystemMetricsIntegration() {
        System.out.println("--- Exemplo 3: Integração SystemMetricsCollector ---");
        
        SystemMetricsCollector metrics = new SystemMetricsCollector();
        
        System.out.println("HW Counters disponível: " + metrics.isHardwareCountersAvailable());
        
        // Capturar baseline
        metrics.captureHardwareBaseline();
        
        // Trabalho
        double result = 0;
        for (int i = 0; i < 5_000_000; i++) {
            result += Math.sin(i) * Math.cos(i);
        }
        System.out.println("Trabalho executado (result = " + result + ")");
        
        // Delta
        HardwareCounters delta = metrics.getHardwareCountersDelta();
        System.out.println("Delta via SystemMetricsCollector:");
        System.out.println("  " + delta.toString());
        System.out.println();
        
        metrics.close();
    }

    /**
     * Exemplo 4: runWithCollection wrapper
     */
    public static void testRunWithCollection() {
        System.out.println("--- Exemplo 4: runWithCollection Wrapper ---");
        
        SystemMetricsCollector metrics = new SystemMetricsCollector();
        
        final long[] result = new long[1];
        
        HardwareCounters counters = metrics.runWithHardwareCounters(() -> {
            // Benchmark code
            long sum = 0;
            for (int i = 0; i < 20_000_000; i++) {
                sum += (i % 7) * (i % 13);
            }
            result[0] = sum;
        });
        
        System.out.println("Resultado do benchmark: " + result[0]);
        System.out.println("Contadores coletados:");
        System.out.println("  " + counters.toString());
        System.out.println();
        
        // Verificar métricas derivadas (conforme manual)
        System.out.println("Métricas Derivadas (conforme manual):");
        System.out.println("  IPC (Instructions Per Cycle): " + 
            (counters.getInstructionsPerCycle() > 0 ? 
                String.format("%.3f", counters.getInstructionsPerCycle()) : "N/A (precisa perf no Linux)"));
        System.out.println("  CPI (Cycles Per Instruction): " + 
            (counters.getCyclesPerInstruction() > 0 ? 
                String.format("%.3f", counters.getCyclesPerInstruction()) : "N/A"));
        System.out.println("  Cache Hit Rate: " + 
            (counters.getCacheReferences() > 0 ? 
                String.format("%.2f%%", counters.getCacheHitRate() * 100) : "N/A"));
        System.out.println("  Branch Prediction Accuracy: " + 
            (counters.getBranchInstructions() > 0 ? 
                String.format("%.2f%%", counters.getBranchPredictionAccuracy() * 100) : "N/A"));
        System.out.println();
        
        metrics.close();
    }
    
    private static String formatNumber(long n) {
        if (n >= 1_000_000_000) return String.format("%.2fG", n / 1_000_000_000.0);
        if (n >= 1_000_000) return String.format("%.2fM", n / 1_000_000.0);
        if (n >= 1_000) return String.format("%.2fK", n / 1_000.0);
        return String.valueOf(n);
    }
}
