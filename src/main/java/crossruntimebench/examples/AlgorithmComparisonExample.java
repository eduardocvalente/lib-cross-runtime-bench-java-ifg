package crossruntimebench.examples;

import crossruntimebench.Benchmark;
import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.reporters.ConsoleReporter;

/**
 * Exemplo de caso de uso real: Otimização de algoritmo de busca.
 * 
 * Compara performance de Linear Search vs Binary Search.
 */
public class AlgorithmComparisonExample {

    public static void main(String[] args) {
        System.out.println("\n========================================");
        System.out.println("  Algorithm Comparison Example");
        System.out.println("========================================\n");

        int[] testData = generateTestData(100_000);
        int target = 50_000;

        System.out.println("Linear Search vs Binary Search comparação");
        System.out.println("-".repeat(50));

        BenchmarkConfig config = new BenchmarkConfig.Builder()
            .withMeasurementIterations(100)
            .withWarmupIterations(50)
            .build();

        // ✅ Linear Search com Supplier (Auto-Blackhole)
        BenchmarkResult linearResult = Benchmark.Run(() -> {
            int index = -1;
            for (int i = 0; i < testData.length; i++) {
                if (testData[i] == target) {
                    index = i;
                    break;
                }
            }
            return index;  // ← Retorna index, Blackhole previne DCE
        }, config);

        // ✅ Binary Search com Supplier (Auto-Blackhole)
        BenchmarkResult binaryResult = Benchmark.Run(() -> {
            int left = 0, right = testData.length - 1;
            int foundIndex = -1;
            while (left <= right) {
                int mid = left + (right - left) / 2;
                if (testData[mid] == target) {
                    foundIndex = mid;
                    break;
                } else if (testData[mid] < target) {
                    left = mid + 1;
                } else {
                    right = mid - 1;
                }
            }
            return foundIndex;  // ← Retorna index, Blackhole previne DCE
        }, config);

        // Display Results
        System.out.printf("Linear Search:  %.3f ms (CV: %.2f%%)%n",
            linearResult.getMeanNs() / 1_000_000.0,
            linearResult.getCvPercent());

        System.out.printf("Binary Search:  %.3f ms (CV: %.2f%%)%n",
            binaryResult.getMeanNs() / 1_000_000.0,
            binaryResult.getCvPercent());

        double speedup = linearResult.getMeanNs() / binaryResult.getMeanNs();
        System.out.printf("Speedup:        %.2fx%n", speedup);

        System.out.println("\nRecommendation:");
        if (speedup > 2.0) {
            System.out.println("✅ Binary Search é significativamente mais rápido (>2x)");
        } else if (speedup > 1.1) {
            System.out.println("⚠️  Binary Search é um pouco mais rápido (~1.1-2x)");
        } else {
            System.out.println("❌ Performance similar ou pior");
        }
    }

    private static int[] generateTestData(int size) {
        int[] data = new int[size];
        for (int i = 0; i < size; i++) {
            data[i] = i;
        }
        return data;
    }
}
