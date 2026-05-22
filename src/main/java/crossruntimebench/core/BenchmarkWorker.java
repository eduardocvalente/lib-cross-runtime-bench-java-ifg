package crossruntimebench.core;

import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.models.BenchmarkResult;
import com.google.gson.Gson;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Worker process para execução isolada de benchmarks.
 * 
 * Este é um entry point para processos filhos criados via ProcessBuilder.
 * 
 * Comunicação:
 * - Recebe via stdin: JSON com config e serializado Runnable
 * - Retorna via stdout: JSON com BenchmarkResult
 * - Erros: stderr
 * 
 * Isolamento alcançado:
 * - Processo separado (GC isolado, Compiler isolado, Cache isolado)
 * - Reset de threads (cada processo tem sua pool)
 * - Reset de file descriptors
 * - Reset de state da aplicação
 * 
 * Overhead: ~100-300ms por processo
 */
public class BenchmarkWorker {
    private static final Gson gson = new Gson();

    /**
     * Main entry point para worker process.
     * 
     * Args:
     * 1. --config <config-json-file>
     * 2. --runnable <runnable-class-name>
     * 3. --fork-number <N>
     * 
     * Example:
     *   java crossruntimebench.core.BenchmarkWorker \
     *     --config /tmp/config.json \
     *     --runnable myapp.MyBenchmark \
     *     --fork-number 0
     */
    public static void main(String[] args) {
        try {
            String configFile = null;
            String runnableClass = null;
            int forkNumber = 0;
            
            // Parse arguments
            for (int i = 0; i < args.length; i++) {
                if ("--config".equals(args[i]) && i + 1 < args.length) {
                    configFile = args[++i];
                } else if ("--runnable".equals(args[i]) && i + 1 < args.length) {
                    runnableClass = args[++i];
                } else if ("--fork-number".equals(args[i]) && i + 1 < args.length) {
                    forkNumber = Integer.parseInt(args[++i]);
                }
            }
            
            if (configFile == null || runnableClass == null) {
                System.err.println("[WORKER] Missing required arguments");
                System.err.println("Usage: BenchmarkWorker --config <file> --runnable <class> --fork-number <N>");
                System.exit(1);
            }
            
            // Load configuration from file
            String configJson = new String(Files.readAllBytes(Paths.get(configFile)));
            BenchmarkConfig config = gson.fromJson(configJson, BenchmarkConfig.class);
            
            // Load and instantiate Runnable
            Runnable action = instantiateRunnable(runnableClass);
            if (action == null) {
                System.err.println("[WORKER] Failed to instantiate: " + runnableClass);
                System.exit(1);
            }
            
            // Execute benchmark
            BenchmarkRunner runner = new BenchmarkRunner(config);
            BenchmarkResult result = runner.run(action);
            
            // Set fork metadata
            result.setForkNumber(forkNumber);
            result.setForkCount(config.getForks());
            result.setProcessIsolated(true);
            
            // Output result as JSON to stdout
            System.out.println(gson.toJson(result));
            System.exit(0);
            
        } catch (Exception e) {
            System.err.println("[WORKER] Error: " + e.getMessage());
            e.printStackTrace(System.err);
            System.exit(1);
        }
    }
    
    /**
     * Instantiate a Runnable from its class name.
     * Supports both default constructors and no-arg constructors.
     */
    private static Runnable instantiateRunnable(String className) {
        try {
            Class<?> clazz = Class.forName(className);
            
            // Check if it implements Runnable
            if (!Runnable.class.isAssignableFrom(clazz)) {
                System.err.println("[WORKER] Class " + className + " does not implement Runnable");
                return null;
            }
            
            // Try to instantiate
            Object instance = clazz.getDeclaredConstructor().newInstance();
            return (Runnable) instance;
            
        } catch (ClassNotFoundException e) {
            System.err.println("[WORKER] Class not found: " + className);
            return null;
        } catch (Exception e) {
            System.err.println("[WORKER] Failed to instantiate " + className + ": " + e.getMessage());
            return null;
        }
    }
}
