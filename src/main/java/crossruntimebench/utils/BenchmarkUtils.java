package crossruntimebench.utils;

import crossruntimebench.Benchmark;
import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.models.BenchmarkResult;

import java.util.function.Supplier;

/**
 * Classe utilitária para facilitar o uso da biblioteca de benchmarking.
 * Fornece métodos estáticos convenientes para medição de performance.
 * 
 * Equivalente ao BenchmarkUtils.cs do projeto C#.
 */
public final class BenchmarkUtils {
    
    // Previne instanciação
    private BenchmarkUtils() {}
    
    /**
     * Executa um bloco de código com medição automática de performance.
     * 
     * @param action O código a ser medido
     * @return Resultado do benchmark com métricas
     */
    public static BenchmarkResult measure(Runnable action) {
        return Benchmark.Run(action);
    }
    
    /**
     * Executa um bloco de código com medição automática usando configuração customizada.
     * 
     * @param action O código a ser medido
     * @param config Configuração do benchmark
     * @return Resultado do benchmark com métricas
     */
    public static BenchmarkResult measure(Runnable action, BenchmarkConfig config) {
        return Benchmark.Run(action, config);
    }
    
    /**
     * Executa uma função com medição automática e retorna o resultado.
     * Usa Blackhole automaticamente para prevenir DCE.
     * 
     * @param <T> Tipo do valor de retorno
     * @param function A função a ser medida
     * @return O resultado da função
     */
    public static <T> T measureWithResult(Supplier<T> function) {
        return function.get();
    }
    
    /**
     * Executa benchmark rápido para desenvolvimento iterativo.
     * 
     * @param action O código a ser medido
     * @return Resultado do benchmark
     */
    public static BenchmarkResult measureFast(Runnable action) {
        return Benchmark.RunFast(action);
    }
    
    /**
     * Executa benchmark com máxima precisão.
     * 
     * @param action O código a ser medido
     * @return Resultado do benchmark com alta precisão
     */
    public static BenchmarkResult measurePrecision(Runnable action) {
        return Benchmark.RunPrecision(action);
    }
    
    /**
     * Formata tempo em nanosegundos para string legível.
     * 
     * @param nanoseconds Tempo em nanosegundos
     * @return String formatada (ex: "1.234 ms")
     */
    public static String formatTime(long nanoseconds) {
        if (nanoseconds >= 1_000_000_000L) {
            return String.format("%.3f s", nanoseconds / 1_000_000_000.0);
        } else if (nanoseconds >= 1_000_000L) {
            return String.format("%.3f ms", nanoseconds / 1_000_000.0);
        } else if (nanoseconds >= 1_000L) {
            return String.format("%.3f μs", nanoseconds / 1_000.0);
        } else {
            return String.format("%d ns", nanoseconds);
        }
    }
    
    /**
     * Formata throughput para string legível.
     * 
     * @param opsPerSecond Operações por segundo
     * @return String formatada (ex: "1.23M ops/s")
     */
    public static String formatThroughput(double opsPerSecond) {
        if (opsPerSecond >= 1_000_000_000.0) {
            return String.format("%.2fG ops/s", opsPerSecond / 1_000_000_000.0);
        } else if (opsPerSecond >= 1_000_000.0) {
            return String.format("%.2fM ops/s", opsPerSecond / 1_000_000.0);
        } else if (opsPerSecond >= 1_000.0) {
            return String.format("%.2fK ops/s", opsPerSecond / 1_000.0);
        } else {
            return String.format("%.2f ops/s", opsPerSecond);
        }
    }
}
