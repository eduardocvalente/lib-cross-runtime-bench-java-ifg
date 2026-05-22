package crossruntimebench.utils;

/**
 * Timer de alta precisão com suporte a múltiplas plataformas.
 * 
 * Documentação (Cap 02): Timers de Alta Precisão
 * ================================================
 * 
 * Diferentes plataformas oferecem diferentes níveis de precisão:
 * 
 * Linux (clock_gettime):
 *   - CLOCK_MONOTONIC: ~1ns (não afetado por NTP/ajustes)
 *   - RDTSC (x86): ~0.3ns (invariant, melhor precisão)
 * 
 * Windows (QueryPerformanceCounter):
 *   - QPC: ~100ns (stável, não afetado por frequency scaling)
 * 
 * macOS (mach_absolute_time):
 *   - ~1-10ns (mais preciso que QPC)
 * 
 * Sistema.nanoTime() em Java:
 *   - Usa plataforma nativa (QPC no Windows, clock_gettime no Linux, etc.)
 *   - Resolução suficiente para a maioria dos benchmarks
 *   - Mas não otimizado para ultra-microbenchmarks
 * 
 * Para ultra-precisão (<1μs), considerar RDTSC ou batch timing.
 * 
 * Nota: Esta classe está disponível em crossruntimebench.utils para
 * consistência com o projeto C# (Utils/HighPrecisionTimer.cs).
 * A implementação original em crossruntimebench.core permanece para
 * compatibilidade retroativa.
 * 
 * Equivalente a CrossRuntimeBench.Utils.HighPrecisionTimer em C#.
 */
public class HighPrecisionTimer {
    
    // ==================== MÉTODOS ESTÁTICOS (Equivalente C#) ====================
    
    /**
     * Frequência do timer em ticks por segundo.
     * Em Java, System.nanoTime() já retorna nanosegundos, então 1 tick = 1 ns.
     * Portanto, Frequency = 1_000_000_000 (1 bilhão).
     */
    public static final long FREQUENCY = 1_000_000_000L;
    
    /**
     * Resolução mínima do timer em nanossegundos.
     * Para System.nanoTime(), tipicamente ~100ns dependendo da plataforma.
     */
    public static final double RESOLUTION_NS = 100.0;
    
    /**
     * Se o timer é de alta resolução.
     * Em Java moderno, System.nanoTime() sempre é de alta resolução.
     */
    public static final boolean IS_HIGH_RESOLUTION = true;
    
    /**
     * Obtém timestamp atual em ticks (nanosegundos em Java).
     * Equivalente a Stopwatch.GetTimestamp() em C#.
     * 
     * @return Timestamp atual em nanosegundos
     */
    public static long getTimestamp() {
        return System.nanoTime();
    }
    
    /**
     * Converte ticks para nanosegundos.
     * Em Java, ticks já são nanosegundos, então retorna o mesmo valor.
     * Mantido para compatibilidade com API do C#.
     * 
     * @param ticks Valor em ticks
     * @return Valor em nanosegundos
     */
    public static long ticksToNanoseconds(long ticks) {
        // Em Java, System.nanoTime() já retorna nanosegundos
        return ticks;
    }
    
    /**
     * Converte ticks para microssegundos.
     * 
     * @param ticks Valor em ticks
     * @return Valor em microssegundos
     */
    public static long ticksToMicroseconds(long ticks) {
        return ticks / 1_000L;
    }
    
    /**
     * Converte ticks para milissegundos.
     * 
     * @param ticks Valor em ticks
     * @return Valor em milissegundos
     */
    public static double ticksToMilliseconds(long ticks) {
        return ticks / 1_000_000.0;
    }
    
    /**
     * Converte nanosegundos para ticks.
     * Em Java, é uma operação identidade.
     * 
     * @param nanoseconds Valor em nanosegundos
     * @return Valor em ticks
     */
    public static long nanosecondsToTicks(long nanoseconds) {
        return nanoseconds;
    }
    
    /**
     * Calcula diferença entre dois timestamps em nanosegundos.
     * 
     * @param start Timestamp inicial
     * @param end Timestamp final
     * @return Diferença em nanosegundos
     */
    public static long elapsedNanoseconds(long start, long end) {
        return ticksToNanoseconds(end - start);
    }
    
    /**
     * Calcula diferença entre dois timestamps em microssegundos.
     * 
     * @param start Timestamp inicial
     * @param end Timestamp final
     * @return Diferença em microssegundos
     */
    public static long elapsedMicroseconds(long start, long end) {
        return ticksToMicroseconds(end - start);
    }
    
    /**
     * Calcula diferença entre dois timestamps em milissegundos.
     * 
     * @param start Timestamp inicial
     * @param end Timestamp final
     * @return Diferença em milissegundos
     */
    public static double elapsedMilliseconds(long start, long end) {
        return ticksToMilliseconds(end - start);
    }
    
    /**
     * Mede o overhead do próprio timer.
     * 
     * @param iterations Número de iterações para medir
     * @return Overhead médio em nanosegundos
     */
    public static double measureTimerOverhead(int iterations) {
        long totalNanos = 0;
        
        for (int i = 0; i < iterations; i++) {
            long start = getTimestamp();
            long end = getTimestamp();
            totalNanos += (end - start);
        }
        
        return (double) totalNanos / iterations;
    }
    
    /**
     * Mede overhead com parâmetros default (1000 iterações).
     * 
     * @return Overhead médio em nanosegundos
     */
    public static double measureTimerOverhead() {
        return measureTimerOverhead(1000);
    }
    
    // ==================== CLASSES INTERNAS (Implementação Original) ====================
    
    /**
     * Interface para diferentes implementações de timer.
     */
    public interface TimerProvider {
        /**
         * Retorna tempo atual em nanosegundos.
         */
        long getCurrentTimeNanos();
        
        /**
         * Nome descritivo do timer para logging.
         */
        String getName();
        
        /**
         * Resolução típica em nanossegundos.
         */
        long getResolutionNanos();
    }
    
    /**
     * Timer baseado em System.nanoTime() (padrão Java).
     * 
     * Vantagens:
     * - Portável (todos os Javas têm)
     * - Não afetado por ajustes de relógio NTP
     * - ~100ns de resolução
     */
    public static class NanoTimer implements TimerProvider {
        
        @Override
        public long getCurrentTimeNanos() {
            return System.nanoTime();
        }
        
        @Override
        public String getName() {
            return "System.nanoTime";
        }
        
        @Override
        public long getResolutionNanos() {
            return 100; // ~100ns em x86
        }
    }
    
    /**
     * Timer baseado em System.currentTimeMillis().
     * 
     * Nota: Muito impreciso (~1ms), usar APENAS para benchmarks longos.
     * NÃO recomendado para microbenchmarks.
     */
    public static class MillisTimer implements TimerProvider {
        
        @Override
        public long getCurrentTimeNanos() {
            return System.currentTimeMillis() * 1_000_000L;
        }
        
        @Override
        public String getName() {
            return "System.currentTimeMillis";
        }
        
        @Override
        public long getResolutionNanos() {
            return 1_000_000; // ~1ms
        }
    }
    
    /**
     * Timer para batch timing (múltiplas iterações por medição).
     * 
     * Usa System.nanoTime() mas mede múltiplas iterações juntas
     * para reduzir overhead de timing em microbenchmarks muito rápidos.
     * 
     * Exemplo de uso:
     * ```java
     * long totalTime = BatchTimer.measure(1000, () -> {
     *     // Este código executa 1000 vezes, mas é medido uma único vez
     *     expensiveComputation();
     * });
     * long timePerIteration = totalTime / 1000;
     * ```
     */
    public static class BatchTimer implements TimerProvider {
        
        private int batchSize = 100; // Padrão
        
        public BatchTimer(int batchSize) {
            this.batchSize = batchSize;
        }
        
        public BatchTimer() {
            this(100);
        }
        
        /**
         * Mede tempo de executar ação múltiplas vezes.
         * Retorna tempo TOTAL (precisa dividir por batchSize para medição).
         */
        public long measureBatch(Runnable action) {
            long start = System.nanoTime();
            for (int i = 0; i < batchSize; i++) {
                action.run();
            }
            return System.nanoTime() - start;
        }
        
        @Override
        public long getCurrentTimeNanos() {
            return System.nanoTime();
        }
        
        @Override
        public String getName() {
            return "Batch Timer (batch size: " + batchSize + ")";
        }
        
        @Override
        public long getResolutionNanos() {
            // Resolução reduzida pelo batch
            return 100 / batchSize;
        }
    }
    
    /**
     * Provedor de timer global.
     * Selecionado automaticamente na primeira chamada.
     */
    private static TimerProvider globalProvider;
    
    static {
        globalProvider = selectBestTimer();
    }
    
    /**
     * Seleciona o melhor timer disponível para a plataforma.
     */
    private static TimerProvider selectBestTimer() {
        // Para Java, System.nanoTime() é suficiente na maioria dos casos
        // Implementações mais avançadas exigiriam JNI/JNA
        
        String os = System.getProperty("os.name").toLowerCase();
        
        // Nota: RDTSC requer JNI, que está fora de escopo aqui
        // Para agora, usar System.nanoTime que é portável e decente
        
        if (os.contains("win")) {
            // Windows: QPC é bom, System.nanoTime() usa QPC
            return new NanoTimer();
        } else if (os.contains("linux")) {
            // Linux: clock_gettime é melhor, mas System.nanoTime() já usa
            return new NanoTimer();
        } else if (os.contains("mac")) {
            // macOS: mach_absolute_time, System.nanoTime() usa
            return new NanoTimer();
        }
        
        return new NanoTimer(); // Fallback
    }
    
    /**
     * Retorna o provedor global de timer.
     */
    public static TimerProvider getProvider() {
        return globalProvider;
    }
    
    /**
     * Muda o provedor global de timer.
     * Útil para testes ou tuning específico.
     */
    public static void setProvider(TimerProvider provider) {
        globalProvider = provider;
    }
    
    /**
     * Mede tempo de execução de uma ação.
     */
    public static long measure(Runnable action) {
        long start = globalProvider.getCurrentTimeNanos();
        action.run();
        return globalProvider.getCurrentTimeNanos() - start;
    }
    
    /**
     * Mede tempo de execução múltiplas vezes (para statisticamente robusteza).
     */
    public static long[] measureMultiple(int iterations, Runnable action) {
        long[] times = new long[iterations];
        for (int i = 0; i < iterations; i++) {
            times[i] = measure(action);
        }
        return times;
    }
    
    /**
     * Retorna informação sobre o timer sendo usado.
     */
    public static String getTimerInfo() {
        return String.format(
            "Timer: %s (Resolution: ~%d ns)",
            globalProvider.getName(),
            globalProvider.getResolutionNanos()
        );
    }
    
    /**
     * Detecta se ultrapassou um tempo limite.
     * Útil para warmup por tempo (não iterações).
     */
    public static class TimedLoop {
        private final long maxDurationNanos;
        private final long startTime;
        private long executedCount = 0;
        
        public TimedLoop(long durationNanos) {
            this.maxDurationNanos = durationNanos;
            this.startTime = globalProvider.getCurrentTimeNanos();
        }
        
        public boolean shouldContinue() {
            long elapsed = globalProvider.getCurrentTimeNanos() - startTime;
            return elapsed < maxDurationNanos;
        }
        
        public void recordExecution() {
            executedCount++;
        }
        
        public long getExecutedCount() {
            return executedCount;
        }
        
        public long getElapsedNanos() {
            return globalProvider.getCurrentTimeNanos() - startTime;
        }
    }
}
