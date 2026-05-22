package crossruntimebench.tests;

import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.core.BenchmarkRunner;
import crossruntimebench.models.BenchmarkExport;
import crossruntimebench.models.BenchmarkResult;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/**
 * Smoke test executável: array de 1000 ints, 3 operações, 100 iter warmup/medição.
 * Saída: JSON completo de cada resultado para análise de campos.
 */
public class SmokeTest {

    private static final int DATA_SIZE = 1000;
    private static int sink = 0; // anti Dead Code Elimination

    public static void main(String[] args) {
        System.out.println("\n============================================================");
        System.out.println("  SMOKE TEST — Java Cross Runtime Benchmark Library");
        System.out.println("============================================================\n");

        // Configuração: 100 warmup, 100 medição, 1 fork (sem isolamento para velocidade)
        BenchmarkConfig config = new BenchmarkConfig.Builder()
            .withWarmupIterations(100)
            .withMeasurementIterations(100)
            .withForks(1)
            .withEnableProcessIsolation(false)
            .withAdaptiveWarmup(false)   // Fixo para garantir exatamente 100 iter
            .withEnableAnomalyDetection(true)
            .build();

        // ─── Preparar dados ───────────────────────────────────────────────
        int[] data = new int[DATA_SIZE];
        for (int i = 0; i < DATA_SIZE; i++) data[i] = i;

        Gson gson = new GsonBuilder().setPrettyPrinting().create();

        // ─── Benchmark 1: Leitura sequencial ──────────────────────────────
        System.out.println("[1/6] Leitura sequencial (array 1000 ints)...");
        BenchmarkRunner runner1 = new BenchmarkRunner(config);
        BenchmarkResult r1 = runner1.run(() -> {
            int sum = 0;
            for (int i = 0; i < data.length; i++) sum += data[i];
            sink = sum;
        });
        r1.setName("leitura-sequencial");
        emitJson(gson, "LEITURA_SEQUENCIAL", r1);

        // ─── Benchmark 2: Escrita sequencial ──────────────────────────────
        System.out.println("[2/6] Escrita sequencial...");
        int[] writeData = new int[DATA_SIZE];
        BenchmarkRunner runner2 = new BenchmarkRunner(config);
        BenchmarkResult r2 = runner2.run(() -> {
            for (int i = 0; i < writeData.length; i++) writeData[i] = i * 2;
        });
        r2.setName("escrita-sequencial");
        emitJson(gson, "ESCRITA_SEQUENCIAL", r2);

        // ─── Benchmark 3: Atualização (read-modify-write) ─────────────────
        System.out.println("[3/6] Atualização...");
        int[] updateData = new int[DATA_SIZE];
        for (int i = 0; i < DATA_SIZE; i++) updateData[i] = i;
        BenchmarkRunner runner3 = new BenchmarkRunner(config);
        BenchmarkResult r3 = runner3.run(() -> {
            for (int i = 0; i < updateData.length; i++) updateData[i] += 1;
        });
        r3.setName("atualizacao");
        emitJson(gson, "ATUALIZACAO", r3);

        // ─── Edge Case 1: Operação muito curta ────────────────────────────
        System.out.println("[4/6] Edge case: operação muito curta...");
        int[] shortArray = new int[1];
        try {
            BenchmarkRunner runner4 = new BenchmarkRunner(config);
            BenchmarkResult r4 = runner4.run(() -> { shortArray[0] = 1; });
            r4.setName("edge-operacao-curta");
            emitJson(gson, "EDGE_CURTA", r4);
        } catch (Exception ex) {
            System.out.println("  EDGE_CURTA EXCEPTION: " + ex.getMessage());
        }

        // ─── Edge Case 2: warmupIterations = 0 ────────────────────────────
        System.out.println("[5/6] Edge case: warmup=0...");
        BenchmarkConfig configW0 = new BenchmarkConfig.Builder()
            .withWarmupIterations(0)
            .withMeasurementIterations(10)
            .withForks(1)
            .withEnableProcessIsolation(false)
            .withAdaptiveWarmup(false)
            .withEnableAnomalyDetection(false)
            .build();
        try {
            BenchmarkRunner runner5 = new BenchmarkRunner(configW0);
            BenchmarkResult r5 = runner5.run(() -> { sink = data[0]; });
            r5.setName("edge-warmup-zero");
            emitJson(gson, "EDGE_WARMUP_ZERO", r5);
        } catch (Exception ex) {
            System.out.println("  EDGE_WARMUP_ZERO EXCEPTION (esperado possível): " + ex.getMessage());
        }

        // ─── Edge Case 3: measurementIterations = 1 ───────────────────────
        System.out.println("[6/6] Edge case: n=1...");
        BenchmarkConfig configN1 = new BenchmarkConfig.Builder()
            .withWarmupIterations(10)
            .withMeasurementIterations(1)
            .withForks(1)
            .withEnableProcessIsolation(false)
            .withAdaptiveWarmup(false)
            .withEnableAnomalyDetection(false)
            .build();
        try {
            BenchmarkRunner runner6 = new BenchmarkRunner(configN1);
            BenchmarkResult r6 = runner6.run(() -> { sink = data[0]; });
            r6.setName("edge-n-um");
            emitJson(gson, "EDGE_N_UM", r6);
        } catch (Exception ex) {
            System.out.println("  EDGE_N_UM EXCEPTION: " + ex.getMessage());
        }

        System.out.println("\n============================================================");
        System.out.println("  SMOKE TEST CONCLUÍDO");
        System.out.println("  Sink (anti-DCE): " + sink);
        System.out.println("============================================================\n");
    }

    private static void emitJson(Gson gson, String label, BenchmarkResult result) {
        System.out.println("\n--- JSON:" + label + " ---");
        BenchmarkExport export = new BenchmarkExport(result.getName(), result);
        System.out.println(gson.toJson(export));
        System.out.println("--- END:" + label + " ---\n");
    }
}
