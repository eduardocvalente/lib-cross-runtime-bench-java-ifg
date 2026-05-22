package crossruntimebench.examples;

import crossruntimebench.Benchmark;
import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.utils.Blackhole;

import java.io.FileWriter;
import java.io.IOException;
import java.util.*;
import java.util.stream.IntStream;

/**
 * Exemplos de uso da biblioteca CrossRuntimeBench - API minimalista.
 * Demonstra as 3 formas de executar benchmarks.
 * 
 * Equivalente ao UsageExample.cs do projeto C#.
 */
public class UsageExample {
    
    public static void main(String[] args) {
        runAllExamples();
    }
    
    public static void runAllExamples() {
        System.out.println("╔════════════════════════════════════════════╗");
        System.out.println("║   CrossRuntimeBench - Exemplos de Uso      ║");
        System.out.println("╚════════════════════════════════════════════╝\n");

        basicBenchmarkExample();
        algorithmComparisonExample();
        customConfigurationExample();
        outputFormatsExample();
    }

    /**
     * Exemplo básico: Benchmark simples com a API padrão.
     */
    private static void basicBenchmarkExample() {
        System.out.println("📊 EXEMPLO 1: Benchmark Simples\n");

        Blackhole blackhole = new Blackhole();

        BenchmarkResult result = Benchmark.Run(() -> {
            // Cálculo que queremos medir
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < 100_000; i++) {
                list.add(i * 2);
            }
            blackhole.consume(list.size());
        });

        System.out.printf("Tempo Médio:     %.3f ms%n", result.getMeanNs() / 1_000_000.0);
        System.out.printf("Mediana:         %.3f ms%n", result.getMedianNs() / 1_000_000.0);
        System.out.printf("Desvio Padrão:   %d ns%n", result.getStdDevNs());
        System.out.printf("Min/Max:         %d / %d ns%n", result.getMinNs(), result.getMaxNs());
        System.out.printf("Coef. Variação:  %.2f%%%n", result.getCvPercent());
        System.out.printf("Amostras:        %d%n", result.getSampleCount());
        System.out.println();
    }

    /**
     * Exemplo: Comparar performance de diferentes implementações.
     */
    private static void algorithmComparisonExample() {
        System.out.println("⚖️  EXEMPLO 2: Comparação de Algoritmos\n");

        final int size = 100_000;
        Blackhole blackhole = new Blackhole();

        // Teste 1: Usando Array
        System.out.println("▶ Array.sum():");
        BenchmarkResult arrayResult = Benchmark.Run(() -> {
            int[] array = IntStream.range(0, size).toArray();
            int sum = 0;
            for (int i = 0; i < array.length; i++) {
                sum += array[i];
            }
            blackhole.consume(sum);
        });
        System.out.printf("  Tempo: %.3f ms%n%n", arrayResult.getMeanNs() / 1_000_000.0);

        // Teste 2: Usando List
        System.out.println("▶ List.sum():");
        BenchmarkResult listResult = Benchmark.Run(() -> {
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                list.add(i);
            }
            int sum = 0;
            for (int item : list) {
                sum += item;
            }
            blackhole.consume(sum);
        });
        System.out.printf("  Tempo: %.3f ms%n%n", listResult.getMeanNs() / 1_000_000.0);

        // Teste 3: Usando Stream
        System.out.println("▶ Stream.sum():");
        BenchmarkResult streamResult = Benchmark.Run(() -> {
            int sum = IntStream.range(0, size).sum();
            blackhole.consume(sum);
        });
        System.out.printf("  Tempo: %.3f ms%n%n", streamResult.getMeanNs() / 1_000_000.0);

        // Resumo
        System.out.println("📋 RESUMO:");
        double arrayMean = arrayResult.getMeanNs();
        double listMean = listResult.getMeanNs();
        double streamMean = streamResult.getMeanNs();
        
        if (arrayMean > 0) {
            System.out.printf("  Array é %.1f%% mais rápido que List%n", 
                ((listMean - arrayMean) / arrayMean) * 100);
            System.out.printf("  Array é %.1f%% mais rápido que Stream%n%n", 
                ((streamMean - arrayMean) / arrayMean) * 100);
        }
    }

    /**
     * Exemplo: Usar configuração personalizada.
     */
    private static void customConfigurationExample() {
        System.out.println("⚙️  EXEMPLO 3: Configuração Personalizada\n");

        BenchmarkConfig config = new BenchmarkConfig.Builder()
            .withWarmupIterations(50)
            .withMeasurementIterations(100)
            .withAdaptiveWarmup(true)
            .withCvTargetPercent(3.0)
            .build();

        Blackhole blackhole = new Blackhole();

        BenchmarkResult result = Benchmark.Run(() -> {
            // Operação que queremos medir com alta precisão
            Map<String, Integer> dict = new HashMap<>();
            for (int i = 0; i < 10_000; i++) {
                dict.put("key_" + i, i);
            }
            blackhole.consume(dict.size());
        }, config);

        System.out.printf("Tempo Médio:     %.3f ms%n", result.getMeanNs() / 1_000_000.0);
        System.out.printf("Coef. Variação:  %.2f%% (alvo: 3.0%%)%n", result.getCvPercent());
        System.out.printf("Estável:         %s%n%n", result.getCvPercent() < 3.0 ? "✅ Sim" : "❌ Não");
    }

    /**
     * Exemplo: Diferentes formatos de saída.
     */
    private static void outputFormatsExample() {
        System.out.println("📤 EXEMPLO 4: Formatos de Saída\n");

        BenchmarkResult result = Benchmark.RunFast(() -> {
            // Simples operação
            int sum = IntStream.range(0, 1000).sum();
        });

        // Formato Console
        System.out.println("1️⃣  Formato Console:");
        System.out.println(result);
        System.out.println();

        // Formato JSON
        System.out.println("2️⃣  Formato JSON:");
        try {
            String filePath = "benchmark_result.json";
            result.exportJson(filePath);
            System.out.printf("✅ Resultado salvo em: %s%n%n", filePath);
        } catch (IOException e) {
            System.err.println("Erro ao salvar JSON: " + e.getMessage());
        }
    }

    /**
     * Exemplo: Usar RunFast() para desenvolvimento iterativo.
     */
    public static void fastModeExample() {
        System.out.println("⚡ MODO RÁPIDO (RunFast)\n");

        Blackhole blackhole = new Blackhole();

        BenchmarkResult result = Benchmark.RunFast(() -> {
            List<Integer> squares = new ArrayList<>();
            for (int i = 0; i < 1000; i++) {
                squares.add(i * i);
            }
            blackhole.consume(squares.size());
        });

        System.out.printf("Tempo: %.3f ms (apenas %d amostras)%n", 
            result.getMeanNs() / 1_000_000.0, result.getSampleCount());
        System.out.println("Ideal para desenvolvimento iterativo\n");
    }

    /**
     * Exemplo: Usar RunPrecision() para análise de produção.
     */
    public static void precisionModeExample() {
        System.out.println("🎯 MODO PRECISÃO (RunPrecision)\n");

        Blackhole blackhole = new Blackhole();

        BenchmarkResult result = Benchmark.RunPrecision(() -> {
            byte[] data = new byte[1024];
            new Random(42).nextBytes(data);
            long sum = 0;
            for (byte b : data) {
                sum += b;
            }
            blackhole.consume(sum);
        });

        System.out.printf("Tempo: %.3f ms%n", result.getMeanNs() / 1_000_000.0);
        System.out.printf("CV: %.2f%% (deve ser < 3%%)%n", result.getCvPercent());
        System.out.printf("Amostras: %d%n", result.getSampleCount());
        System.out.println("Ideal para análise de produção e decisões críticas\n");
    }
}
