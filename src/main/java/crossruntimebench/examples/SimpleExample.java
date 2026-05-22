package crossruntimebench.examples;

import crossruntimebench.Benchmark;
import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.reporters.ConsoleReporter;
import crossruntimebench.reporters.JsonReporter;
import java.util.ArrayList;
import java.util.List;

/**
 * Exemplo simples de uso da biblioteca de benchmarking.
 * 
 * Demonstra os 3 métodos principais:
 * - runFast(): Para desenvolvimento iterativo (~1-5s)
 * - run(): Para validação normal (~10-30s)
 * - runPrecision(): Para análise crítica (~2-5min)
 */
public class SimpleExample {

    public static void main(String[] args) {
        System.out.println("========================================");
        System.out.println("  Cross Runtime Benchmark Library - Java Advanced Edition");
        System.out.println("========================================\n");

        try {
            simpleBenchmarkUsage();
            parameterizedBenchmark();
            comparisonBenchmark();
        } catch (Exception ex) {
            System.err.println("Benchmark failed: " + ex.getMessage());
            ex.printStackTrace();
            System.exit(1);
        }
    }

    /**
     * Exemplo 1: Uso simples - Benchmark com configuração padrão.
     */
    public static void simpleBenchmarkUsage() {
        System.out.println("\n1. USO SIMPLES - Benchmark básico");
        System.out.println("-".repeat(50));
        
        // ✅ USO CORRETO COM SUPPLIER (Auto-Blackhole)
        BenchmarkResult result = Benchmark.Run(() -> {
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < 10_000; i++) {
                list.add(i);
            }
            return list;  // ← Retorna lista, Blackhole previne DCE
        });

        ConsoleReporter reporter = new ConsoleReporter();
        reporter.report(result);
    }

    /**
     * Exemplo 2: Benchmark rápido para desenvolvimento.
     */
    public static void quickDevelopmentBenchmark() {
        System.out.println("\n2. DESENVOLVIMENTO RÁPIDO - runFast() em 1-5s");
        System.out.println("-".repeat(50));
        
        // ✅ COM SUPPLIER (Auto-Blackhole)
        BenchmarkResult result = Benchmark.RunFast(() -> {
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < 5_000; i++) {
                list.add(i);
            }
            return list;  // ← Blackhole previne DCE
        });

        ConsoleReporter reporter = new ConsoleReporter();
        reporter.report(result);
    }

    /**
     * Exemplo 3: Benchmark parametrizado com configuração customizada.
     */
    public static void parameterizedBenchmark() {
        System.out.println("\n3. BENCHMARK PARAMETRIZADO - Diferentes tamanhos");
        System.out.println("-".repeat(50));
        
        int[] sizes = {1_000, 5_000, 10_000};
        
        for (int size : sizes) {
            BenchmarkConfig config = new BenchmarkConfig.Builder()
                .withMeasurementIterations(50)
                .withWarmupIterations(50)
                .build();
            
            // ✅ COM SUPPLIER (Auto-Blackhole)
            BenchmarkResult result = Benchmark.Run(() -> {
                List<Integer> list = new ArrayList<>(size);
                for (int i = 0; i < size; i++) {
                    list.add(i);
                }
                return list;  // ← Blackhole previne DCE
            }, config);
            
            System.out.printf("Size: %6d - Mean: %8.3f ms (CV: %.2f%%)%n",
                size,
                result.getMeanNs() / 1_000_000.0,
                result.getCvPercent());
        }
    }

    /**
     * Exemplo 4: Comparação entre duas implementações.
     */
    public static void comparisonBenchmark() {
        System.out.println("\n4. COMPARAÇÃO - ArrayList vs LinkedList");
        System.out.println("-".repeat(50));
        
        BenchmarkConfig config = new BenchmarkConfig.Builder()
            .withMeasurementIterations(50)
            .build();
        
        // ✅ COM SUPPLIER (Auto-Blackhole)
        BenchmarkResult arrayListResult = Benchmark.Run(() -> {
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < 10_000; i++) {
                list.add(i);
            }
            return list;  // ← Blackhole previne DCE
        }, config);
        
        // ✅ COM SUPPLIER (Auto-Blackhole)
        @SuppressWarnings("unchecked")
        BenchmarkResult linkedListResult = Benchmark.Run(() -> {
            List<Integer> list = new java.util.LinkedList<>();
            for (int i = 0; i < 10_000; i++) {
                list.add(i);
            }
            return list;  // ← Blackhole previne DCE
        }, config);
        
        double speedup = arrayListResult.getMeanNs() > 0 
            ? linkedListResult.getMeanNs() / arrayListResult.getMeanNs()
            : 1.0;
        
        System.out.printf("ArrayList:   %.3f ms (CV: %.2f%%)%n",
            arrayListResult.getMeanNs() / 1_000_000.0,
            arrayListResult.getCvPercent());
        
        System.out.printf("LinkedList:  %.3f ms (CV: %.2f%%)%n",
            linkedListResult.getMeanNs() / 1_000_000.0,
            linkedListResult.getCvPercent());
        
        System.out.printf("Speedup:     %.2fx%n", speedup);
    }

    /**
     * Exemplo 5: Exportar resultados em JSON.
     */
    public static void exportResultsExample() {
        System.out.println("\n5. EXPORTAÇÃO - JSON Report");
        System.out.println("-".repeat(50));
        
        BenchmarkResult result = Benchmark.Run(() -> {
            int sum = 0;
            for (int i = 0; i < 1_000; i++) {
                sum += i;
            }
        });

        result.setName("IntegerSumBenchmark");
        
        JsonReporter jsonReporter = new JsonReporter("benchmark-result.json");
        jsonReporter.report(result);
        
        System.out.println("Resultado exportado para: benchmark-result.json");
    }

    /**
     * Exemplo 6: Alta precisão para decisões críticas.
     */
    public static void highPrecisionBenchmark() {
        System.out.println("\n6. ALTA PRECISÃO - runPrecision() em 2-5min");
        System.out.println("-".repeat(50));
        
        System.out.println("⏳ Aguardando análise de alta precisão (pode levar alguns minutos)...");
        
        BenchmarkResult result = Benchmark.RunPrecision(() -> {
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < 10_000; i++) {
                list.add(i);
            }
        });

        System.out.printf("Result with high precision:%n");
        System.out.printf("  Mean: %.3f ms%n", result.getMeanNs() / 1_000_000.0);
        System.out.printf("  CV: %.2f%% (should be < 3%%)%n", result.getCvPercent());
        System.out.printf("  Samples: %d%n", result.getSampleCount());
    }
}
