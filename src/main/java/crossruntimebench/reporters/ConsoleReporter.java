package crossruntimebench.reporters;

import crossruntimebench.models.BenchmarkResult;

/**
 * Reporter que exibe resultados de benchmarks no console.
 * Implementa formatação legível para análise rápida.
 * 
 * Espelha estrutura do ConsoleReporter.cs do projeto C#.
 */
public class ConsoleReporter implements IReporter {

    @Override
    public void report(BenchmarkResult result) {
        System.out.println();
        System.out.println("═══════════════════════════════════════════════════════════");
        System.out.printf("  BENCHMARK: %s%n", result.getName() != null ? result.getName() : "Unnamed");
        System.out.println("═══════════════════════════════════════════════════════════");
        System.out.println();
        
        // Timing
        System.out.println("  [TIMING]");
        System.out.printf("     Mean:   %.3f ms (%,d ns)%n", 
            result.getMeanNs() / 1_000_000.0, result.getMeanNs());
        System.out.printf("     Median: %.3f ms (%,d ns)%n", 
            result.getMedianNs() / 1_000_000.0, result.getMedianNs());
        System.out.printf("     StdDev: %.3f ms (%,d ns)%n", 
            result.getStdDevNs() / 1_000_000.0, result.getStdDevNs());
        System.out.printf("     Min:    %.3f ms%n", result.getMinNs() / 1_000_000.0);
        System.out.printf("     Max:    %.3f ms%n", result.getMaxNs() / 1_000_000.0);
        System.out.println();
        
        // Estatísticas
        System.out.println("  [STATISTICS]");
        System.out.printf("     CV%%:        %.2f%%%n", result.getCvPercent());
        System.out.printf("     Samples:    %d%n", result.getSampleCount());
        
        // Confidence Interval (como C#)
        if (result.getConfidenceIntervalLowerNs() > 0) {
            System.out.printf("     IC 95%%:     [%.3f, %.3f] ms%n", 
                result.getConfidenceIntervalLowerNs() / 1_000_000.0,
                result.getConfidenceIntervalUpperNs() / 1_000_000.0);
            System.out.printf("     Margem:     ±%.2f%%%n", result.getMarginOfErrorPercent());
        }
        System.out.println();
        
        // Throughput (como C#)
        if (result.getThroughput() != null && result.getThroughput().getOpsPerSecond() > 0) {
            System.out.println("  [THROUGHPUT]");
            System.out.printf("     Ops/sec: %,.2f%n", result.getThroughput().getOpsPerSecond());
            System.out.println();
        }
        
        // Hardware Counters (como C#)
        if (result.getHardwareCounters() != null && result.getHardwareCounters().isAvailable()) {
            System.out.println("  [HARDWARE COUNTERS]");
            var hw = result.getHardwareCounters();
            
            if (hw.getCycles() > 0) {
                System.out.printf("     Cycles:       %,d%n", hw.getCycles());
            }
            if (hw.getInstructions() > 0) {
                System.out.printf("     Instructions: %,d%n", hw.getInstructions());
                System.out.printf("     IPC:          %.3f%n", hw.getInstructionsPerCycle());
                System.out.printf("     CPI:          %.3f%n", hw.getCyclesPerInstruction());
            }
            
            if (hw.getCacheReferences() > 0) {
                System.out.printf("     Cache Refs:   %,d%n", hw.getCacheReferences());
                System.out.printf("     Cache Misses: %,d%n", hw.getCacheMisses());
                System.out.printf("     Miss Rate:    %.2f%%%n", hw.getCacheMissRate());
            }
            
            if (hw.getBranchInstructions() > 0) {
                System.out.printf("     Branches:     %,d%n", hw.getBranchInstructions());
                System.out.printf("     Branch Miss:  %,d%n", hw.getBranchMisses());
                System.out.printf("     Mispred Rate: %.2f%%%n", hw.getBranchMispredictionRate());
            }
            
            if (hw.getContextSwitches() > 0) {
                System.out.printf("     Ctx Switches: %,d%n", hw.getContextSwitches());
            }
            
            if (hw.getPageFaults() > 0) {
                System.out.printf("     Page Faults:  %,d%n", hw.getPageFaults());
            }
            System.out.println();
        }
        
        // Memory (como C#)
        if (result.getMemory() != null) {
            System.out.println("  [MEMORY]");
            System.out.printf("     RSS:        %.2f MB%n", result.getMemory().getRssBytes() / 1024.0 / 1024.0);
            System.out.printf("     Heap:       %.2f MB%n", result.getMemory().getHeapBytes() / 1024.0 / 1024.0);
            System.out.printf("     Total:      %.2f MB%n", result.getMemory().getTotalBytes() / 1024.0 / 1024.0);
            System.out.println();
        }
        
        // GC (como C#)
        if (result.getGcMetrics() != null) {
            System.out.println("  [GARBAGE COLLECTION]");
            System.out.printf("     Gen0: %d%n", result.getGcMetrics().getGen0Collections());
            System.out.printf("     Gen1: %d%n", result.getGcMetrics().getGen1Collections());
            System.out.printf("     Gen2: %d%n", result.getGcMetrics().getGen2Collections());
            System.out.println();
        }
        
        // Metadados
        if (result.getFilteredOutliers() > 0 || result.getForkCount() > 1) {
            System.out.println("  [METADATA]");
            if (result.getFilteredOutliers() > 0) {
                System.out.printf("     Outliers removidos: %d (%s)%n", 
                    result.getFilteredOutliers(), 
                    result.getOutlierDetectionMethod() != null ? result.getOutlierDetectionMethod() : "IQR");
            }
            if (result.getForkCount() > 1) {
                System.out.printf("     Forks: %d/%d%n", result.getForkNumber() + 1, result.getForkCount());
            }
            if (result.isProcessIsolated()) {
                System.out.println("     Isolamento: Processo separado");
            }
            System.out.println();
        }
        
        // Anomaly Analysis (novo v2.0)
        if (result.hasAnomalies() || result.hasDrift()) {
            System.out.println("  [ANOMALY ANALYSIS]");
            System.out.printf("     Severity: %s%n", result.getAnomalySeverity());
            
            if (result.hasDrift()) {
                System.out.printf("     Drift: %s (%.2f%%)%n", result.getDriftType(), result.getDriftMagnitudePercent());
            } else {
                System.out.println("     Drift: None");
            }
            
            if (result.hasAnomalies()) {
                System.out.println("     ⚠️  Anomalias detectadas - verifique o relatório detalhado");
            }
            System.out.println();
        }
        
        // Interpretação (como C#)
        System.out.println("  [INTERPRETATION]");
        double cv = result.getCvPercent();
        if (cv < 2.0) {
            System.out.println("     [OK] Excelente - CV% < 2% (muito confiável)");
        } else if (cv < 5.0) {
            System.out.println("     [OK] Bom - CV% < 5% (confiável)");
        } else if (cv < 10.0) {
            System.out.println("     [!!] Aceitável - CV% < 10% (variação moderada)");
        } else {
            System.out.println("     [XX] Pobre - CV% > 10% (considere mais iterações ou HighPrecision)");
        }
        
        System.out.println();
        System.out.println("═══════════════════════════════════════════════════════════");
        System.out.println();
    }

    @Override
    public String getName() {
        return "ConsoleReporter";
    }
}
