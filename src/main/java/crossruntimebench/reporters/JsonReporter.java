package crossruntimebench.reporters;

import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.models.BenchmarkExport;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Reporter que exporta resultados em formato JSON compatível com C#.
 * 
 * Segue exatamente a estrutura:
 * {
 *   "export_date": "2026-02-16T12:34:56Z",
 *   "benchmark_name": "example_benchmark",
 *   "metrics": { ... },
 *   "environment": { ... }
 * }
 * 
 * Implementa IReporter para consistência com projeto C#.
 */
public class JsonReporter implements IReporter {
    private final String filePath;
    private final String benchmarkName;
    private final Gson gson;

    public JsonReporter(String filePath) {
        this(filePath, "unnamed_benchmark");
    }
    
    public JsonReporter(String filePath, String benchmarkName) {
        this.filePath = filePath;
        this.benchmarkName = benchmarkName;
        this.gson = new GsonBuilder().setPrettyPrinting().create();
    }

    @Override
    public void report(BenchmarkResult result) {
        try (FileWriter writer = new FileWriter(filePath)) {
            // Converter para a estrutura de exportação compatível com C#
            BenchmarkExport export = new BenchmarkExport(benchmarkName, result);
            String json = gson.toJson(export);
            writer.write(json);
            System.out.println("[JSON REPORTER] Resultado exportado para: " + filePath);
            System.out.println("[JSON REPORTER] Formato compatível com C# CrossRuntimeBench");
        } catch (IOException e) {
            System.err.println("[JSON REPORTER] Erro ao exportar: " + e.getMessage());
            e.printStackTrace();
        }
    }

    @Override
    public String getName() {
        return "JsonReporter (C# Compatible)";
    }
}
