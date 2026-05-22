package crossruntimebench.examples;

import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.core.BenchmarkRunner;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.utils.Blackhole;

import java.util.Random;

/**
 * Casos de uso práticos com Hardware Counters.
 * 
 * Equivalente ao HardwareCountersPracticalUsage.cs do projeto C#.
 */
public class HardwareCountersPracticalUsage {
    
    public static void main(String[] args) {
        runAllUseCases();
    }
    
    /**
     * Executa todos os exemplos práticos
     */
    public static void runAllUseCases() {
        System.out.println("╔════════════════════════════════════════════╗");
        System.out.println("║   Hardware Counters - Casos Práticos       ║");
        System.out.println("╚════════════════════════════════════════════╝\n");

        memoryAccessPatternAnalysis();
        System.out.println("\n" + "─".repeat(60) + "\n");
        
        branchPredictionAnalysis();
        System.out.println("\n" + "─".repeat(60) + "\n");
        
        loopOptimizationImpact();
        System.out.println("\n" + "─".repeat(60) + "\n");
        
        stringOperationsPerformance();
    }

    /**
     * Análise de padrões de acesso à memória
     * Demonstra o impacto de localidade de cache
     */
    private static void memoryAccessPatternAnalysis() {
        System.out.println("1️⃣  ANÁLISE DE PADRÕES DE ACESSO À MEMÓRIA\n");
        System.out.println("   Comparando: Acesso sequencial vs. Random access\n");

        final int arraySize = 100_000;
        int[] data = new int[arraySize];
        for (int i = 0; i < arraySize; i++) {
            data[i] = i * 2;
        }

        BenchmarkConfig config = new BenchmarkConfig.Builder()
            .withWarmupIterations(10)
            .withMeasurementIterations(20)
            .withAdaptiveWarmup(true)
            .build();

        BenchmarkRunner runner = new BenchmarkRunner(config);
        Blackhole blackhole = new Blackhole();

        // Teste 1: Acesso sequencial (boa localidade, poucos cache misses)
        System.out.println("   ▶ Acesso SEQUENCIAL (stride=1):");
        BenchmarkResult seqResult = runner.run(() -> {
            long sum = 0;
            for (int i = 0; i < data.length; i++) {
                sum += data[i];
            }
            blackhole.consume(sum);
        });

        // Teste 2: Acesso com grande stride (má localidade, muitos cache misses)
        System.out.println("     Medindo...");
        BenchmarkResult strideResult = runner.run(() -> {
            long sum = 0;
            final int stride = 16;
            for (int i = 0; i < data.length; i += stride) {
                sum += data[i];
            }
            blackhole.consume(sum);
        });

        printAccessPatternComparison(seqResult, strideResult);
    }

    /**
     * Análise de predição de branches
     * O compilador pode otimizar melhor com padrões previsíveis
     */
    private static void branchPredictionAnalysis() {
        System.out.println("2️⃣  ANÁLISE DE PREDIÇÃO DE BRANCHES\n");
        System.out.println("   Comparando: Branches previsíveis vs. Imprevisíveis\n");

        BenchmarkConfig config = new BenchmarkConfig.Builder()
            .withWarmupIterations(10)
            .withMeasurementIterations(20)
            .withAdaptiveWarmup(true)
            .build();

        BenchmarkRunner runner = new BenchmarkRunner(config);
        Blackhole blackhole = new Blackhole();

        // Teste 1: Branch previsível (padrão claro)
        System.out.println("   ▶ Branch PREVISÍVEL:");
        BenchmarkResult predictableResult = runner.run(() -> {
            int sum = 0;
            for (int i = 0; i < 10_000; i++) {
                if (i < 5_000) {  // Branch sempre true na primeira metade
                    sum += i;
                } else {
                    sum -= i;
                }
            }
            blackhole.consume(sum);
        });

        // Teste 2: Branch imprevisível (aleatório)
        System.out.println("     Medindo...");
        BenchmarkResult unpredictableResult = runner.run(() -> {
            Random rng = new Random(42);
            int sum = 0;
            for (int i = 0; i < 10_000; i++) {
                if (rng.nextInt() % 2 == 0) {  // Padrão aleatório
                    sum += i;
                } else {
                    sum -= i;
                }
            }
            blackhole.consume(sum);
        });

        printBranchAnalysis(predictableResult, unpredictableResult);
    }

    /**
     * Análise de impacto de otimizações de loop
     */
    private static void loopOptimizationImpact() {
        System.out.println("3️⃣  IMPACTO DE OTIMIZAÇÕES DE LOOP\n");
        System.out.println("   Comparando: Loop simples vs. Loop unrolling\n");

        BenchmarkConfig config = new BenchmarkConfig.Builder()
            .withWarmupIterations(10)
            .withMeasurementIterations(25)
            .withAdaptiveWarmup(true)
            .build();

        BenchmarkRunner runner = new BenchmarkRunner(config);
        Blackhole blackhole = new Blackhole();

        // Teste 1: Loop simples
        System.out.println("   ▶ Loop SIMPLES (4 iterações internas):");
        BenchmarkResult simpleResult = runner.run(() -> {
            long result = 0;
            for (int i = 0; i < 1_000_000; i++) {
                result += i;
            }
            blackhole.consume(result);
        });

        // Teste 2: Loop unrolling manual (4 operações por iteração)
        System.out.println("     Medindo...");
        BenchmarkResult unrolledResult = runner.run(() -> {
            long result = 0;
            for (int i = 0; i < 1_000_000; i += 4) {
                result += i;
                result += i + 1;
                result += i + 2;
                result += i + 3;
            }
            blackhole.consume(result);
        });

        printLoopOptimizationImpact(simpleResult, unrolledResult);
    }

    /**
     * Análise de performance de operações com strings
     */
    private static void stringOperationsPerformance() {
        System.out.println("4️⃣  PERFORMANCE DE OPERAÇÕES COM STRINGS\n");
        System.out.println("   Comparando: StringBuilder vs. String concatenation\n");

        BenchmarkConfig config = new BenchmarkConfig.Builder()
            .withWarmupIterations(10)
            .withMeasurementIterations(20)
            .withAdaptiveWarmup(true)
            .build();

        BenchmarkRunner runner = new BenchmarkRunner(config);
        Blackhole blackhole = new Blackhole();

        // Teste 1: StringBuilder (eficiente)
        System.out.println("   ▶ StringBuilder:");
        BenchmarkResult sbResult = runner.run(() -> {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 1_000; i++) {
                sb.append("item").append(i).append(",");
            }
            blackhole.consume(sb.toString());
        });

        // Teste 2: String concatenation (ineficiente)
        System.out.println("     Medindo...");
        BenchmarkResult concatResult = runner.run(() -> {
            String result = "";
            for (int i = 0; i < 1_000; i++) {
                result += "item" + i + ",";
            }
            blackhole.consume(result);
        });

        printStringOperationsComparison(sbResult, concatResult);
    }

    // ==================== Métodos de Impressão de Resultados ====================

    private static void printAccessPatternComparison(BenchmarkResult seqResult, BenchmarkResult strideResult) {
        System.out.println("\n   📊 RESULTADOS:");
        System.out.printf("      Sequencial:  %.3f ms (CV: %.2f%%)%n",
            seqResult.getMeanNs() / 1_000_000.0, seqResult.getCvPercent());
        System.out.printf("      Stride-16:   %.3f ms (CV: %.2f%%)%n",
            strideResult.getMeanNs() / 1_000_000.0, strideResult.getCvPercent());
        
        if (seqResult.getMeanNs() > 0 && strideResult.getMeanNs() > 0) {
            double speedup = strideResult.getMeanNs() / (double) seqResult.getMeanNs();
            System.out.printf("      Speedup:     %.2fx (sequencial é mais rápido)%n", speedup);
        }
        
        System.out.println("\n   💡 INSIGHT: Acesso sequencial aproveita prefetch de cache");
    }

    private static void printBranchAnalysis(BenchmarkResult predictable, BenchmarkResult unpredictable) {
        System.out.println("\n   📊 RESULTADOS:");
        System.out.printf("      Previsível:    %.3f ms (CV: %.2f%%)%n",
            predictable.getMeanNs() / 1_000_000.0, predictable.getCvPercent());
        System.out.printf("      Imprevisível:  %.3f ms (CV: %.2f%%)%n",
            unpredictable.getMeanNs() / 1_000_000.0, unpredictable.getCvPercent());
        
        if (predictable.getMeanNs() > 0 && unpredictable.getMeanNs() > 0) {
            double slowdown = unpredictable.getMeanNs() / (double) predictable.getMeanNs();
            System.out.printf("      Slowdown:      %.2fx (imprevisível é mais lento)%n", slowdown);
        }
        
        System.out.println("\n   💡 INSIGHT: Branches previsíveis permitem melhor pipeline de CPU");
    }

    private static void printLoopOptimizationImpact(BenchmarkResult simple, BenchmarkResult unrolled) {
        System.out.println("\n   📊 RESULTADOS:");
        System.out.printf("      Loop Simples:   %.3f ms (CV: %.2f%%)%n",
            simple.getMeanNs() / 1_000_000.0, simple.getCvPercent());
        System.out.printf("      Loop Unrolled:  %.3f ms (CV: %.2f%%)%n",
            unrolled.getMeanNs() / 1_000_000.0, unrolled.getCvPercent());
        
        if (simple.getMeanNs() > 0 && unrolled.getMeanNs() > 0) {
            double speedup = simple.getMeanNs() / (double) unrolled.getMeanNs();
            if (speedup > 1.0) {
                System.out.printf("      Speedup:        %.2fx (unrolled é mais rápido)%n", speedup);
            } else {
                System.out.printf("      Speedup:        %.2fx (JIT já otimiza automaticamente)%n", speedup);
            }
        }
        
        System.out.println("\n   💡 INSIGHT: JIT pode fazer loop unrolling automaticamente");
    }

    private static void printStringOperationsComparison(BenchmarkResult sb, BenchmarkResult concat) {
        System.out.println("\n   📊 RESULTADOS:");
        System.out.printf("      StringBuilder:  %.3f ms (CV: %.2f%%)%n",
            sb.getMeanNs() / 1_000_000.0, sb.getCvPercent());
        System.out.printf("      Concatenation:  %.3f ms (CV: %.2f%%)%n",
            concat.getMeanNs() / 1_000_000.0, concat.getCvPercent());
        
        if (sb.getMeanNs() > 0 && concat.getMeanNs() > 0) {
            double speedup = concat.getMeanNs() / (double) sb.getMeanNs();
            System.out.printf("      Speedup:        %.2fx (StringBuilder é mais rápido)%n", speedup);
        }
        
        System.out.println("\n   💡 INSIGHT: StringBuilder evita criação de objetos intermediários");
    }
}
