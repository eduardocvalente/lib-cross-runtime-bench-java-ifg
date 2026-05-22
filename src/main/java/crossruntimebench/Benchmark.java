package crossruntimebench;

import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.core.BenchmarkRunner;
import crossruntimebench.core.ProcessBenchmarkRunner;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.statistics.AdvancedStatistics;
import crossruntimebench.utils.Blackhole;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/**
 * API pública minimalista para benchmarking — suporta Runnable e Supplier.
 * 
 * ⚠️ IMPORTANTE: Para código que retorna valores, use as variantes Supplier<T>
 * que usam Blackhole automaticamente para prevenir Dead Code Elimination (DCE).
 * 
 * Garante medições confiáveis através de:
 * - Warmup adaptativo com detecção de estabilidade (CV% < 5%)
 * - Análise estatística completa (média, mediana, outliers, IC95%)
 * - Coleta automática de hardware counters (ciclos, instruções, CPI)
 * - CPU affinity pinning (reduz variação em 15-30%)
 * - Process isolation para análises críticas (reduz variação em 30-50%)
 * 
 * Exemplo de uso completo:
 * <code>
 * // Desenvolvimento rápido: Feedback em 1-3 segundos
 * var result = Benchmark.runFast(() -> myAlgorithm());
 * 
 * // Validação normal: Resultado confiável em 10-30 segundos
 * var result = Benchmark.run(() -> myAlgorithm());
 * 
 * // Análise crítica: Máxima precisão em 2-5 minutos
 * var result = Benchmark.runPrecision(() -> myAlgorithm());
 * </code>
 */
public class Benchmark {
    
    /**
     * Executa benchmark com configuração padrão balanceada.
     * 
     * Use este método para 90% dos casos — oferece ótima combinação de velocidade e precisão.
     * 
     * Configuração:
     * - Warmup: 100 iterações com detecção de estabilidade (CV% < 5%)
     * - Medição: 50 iterações
     * - Outliers: Removidos via IQR (Tukey)
     * - Execução: ~10-30 segundos
     * 
     * Exemplo:
     * <code>
     * var result = Benchmark.run(() -> {
     *     var list = new java.util.ArrayList<Integer>();
     *     for (int i = 0; i < 10_000; i++)
     *         list.add(i);
     * });
     * 
     * System.out.println("Tempo: " + result.getMeanNs()/1_000_000 + " ms");
     * System.out.println("Estável: " + result.getCvPercent() + "% CV");
     * </code>
     * 
     * Parametrização:
     * <code>
     * var config = new BenchmarkConfig.Builder()
     *     .withMeasurementIterations(100)  // Mais iterações = mais precisão
     *     .build();
     * var result = Benchmark.run(() -> myCode(), config);
     * </code>
     * 
     * @param action Código a ser medido
     * @param config Configuração (null = BenchmarkConfig.DEFAULT)
     * @return BenchmarkResult com todas as métricas coletadas
     */
    public static BenchmarkResult Run(Runnable action, BenchmarkConfig config) {
        BenchmarkConfig finalConfig = config != null ? config : BenchmarkConfig.DEFAULT;
        return executeWithForking(action, finalConfig);
    }
    
    /**
     * Executa benchmark com isolamento de processo quando forks > 1.
     * 
     * Conforme manual técnico (Cap 04 - Forking):
     * - Forks > 1: Usa ProcessBenchmarkRunner para isolamento de estado
     * - Forks = 1: Usa BenchmarkRunner diretamente (mais rápido)
     * 
     * Benefícios do forking:
     * - Eliminação de estado acumulado entre benchmarks
     * - Isolamento de configurações JIT (cada fork tem seu próprio warmup)
     * - Prevenção de interferência de cache
     * - Reset completo de recursos
     */
    private static BenchmarkResult executeWithForking(Runnable action, BenchmarkConfig config) {
        if (config.getForks() > 1) {
            // Usa ProcessBenchmarkRunner para isolamento de estado entre forks
            ProcessBenchmarkRunner runner = new ProcessBenchmarkRunner(config);
            return runner.run(action);
        } else {
            // Fork único: execução direta (mais rápido)
            BenchmarkRunner runner = new BenchmarkRunner(config);
            return runner.run(action);
        }
    }

    /**
     * Executa benchmark com configuração padrão balanceada.
     * 
     * @param action Código a ser medido
     * @return BenchmarkResult com todas as métricas coletadas
     */
    public static BenchmarkResult Run(Runnable action) {
        return Run(action, null);
    }

    /**
     * Executa benchmark rápido para desenvolvimento iterativo.
     * 
     * Use durante refatoração para feedback rápido. Menos preciso que run(),
     * mas executado em 1-5 segundos.
     * 
     * Exemplo:
     * <code>
     * // Teste antigo
     * var before = Benchmark.runFast(() -> oldImplementation());
     * 
     * // [Refatora código aqui...]
     * 
     * // Teste novo
     * var after = Benchmark.runFast(() -> newImplementation());
     * 
     * if (after.getMeanNs() < before.getMeanNs() * 0.95)
     *     System.out.println("✅ Otimização detectada (>5% mais rápido)");
     * </code>
     * 
     * ⚠️ Aviso: Resultado menos preciso que run(). Valide com run() antes de commit.
     * 
     * Configuração interna:
     * - Warmup: 10 iterações rápidas
     * - Medição: 10 iterações
     * - Total: ~1-5 segundos
     * 
     * @param action Código a ser medido
     * @return BenchmarkResult com métricas básicas
     */
    public static BenchmarkResult RunFast(Runnable action) {
        // FAST usa forks=1 para velocidade (sem overhead de forking)
        BenchmarkRunner runner = new BenchmarkRunner(BenchmarkConfig.FAST);
        return runner.run(action);
    }

    /**
     * Executa benchmark com máxima precisão para análises críticas.
     * 
     * Use para:
     * - Validar otimizações importantes
     * - Detectar regressões em produção
     * - Comparar algoritmos para decisão arquitetônica
     * - Análise de performance com stakeholders
     * 
     * Exemplo:
     * <code>
     * // Validar que otimização de database query realmente funciona
     * var result = Benchmark.runPrecision(() -> {
     *     try (var db = new MyDbContext()) {
     *         return db.getUsers().stream()
     *             .filter(u -> u.isActive())
     *             .collect(java.util.stream.Collectors.toList());
     *     }
     * });
     * 
     * if (result.getCvPercent() < 3.0)
     *     System.out.println("✅ Resultado extremamente confiável (CV<3%)");
     * else
     *     System.out.println("⚠️ Resultado moderadamente confiável (CV=" + result.getCvPercent() + "%)");
     * </code>
     * 
     * Características:
     * - Warmup: 200 iterações (com detecção de estabilidade CV% < 5%)
     * - Medição: 200 iterações
     * - CPU Affinity: Habilitado (3-4 cores isolados)
     * - Hardware Counters: Ciclos, instruções, CPI/IPC (se suportado)
     * - Resposta: 2-5 minutos
     * 
     * Interpretação:
     * - CV% < 3%: ✅ Resultado muito confiável
     * - CV% < 5%: ✅ Resultado confiável
     * - CV% < 10%: ⚠️ Resultado aceitável, considere investigar se muito alto
     * - CV% > 10%: ❌ Resultado pouco confiável, investigar background tasks
     * 
     * @param action Código a ser medido
     * @return BenchmarkResult com máxima precision
     */
    public static BenchmarkResult RunPrecision(Runnable action) {
        // HIGH_PRECISION usa forks=5 para máximo isolamento
        return executeWithForking(action, BenchmarkConfig.HIGH_PRECISION);
    }

    // ==================== Supplier Variants (Auto-Blackhole) ====================
    
    /**
     * Executa benchmark com Supplier que retorna valor.
     * 
     * ✅ USO RECOMENDADO - Usa Blackhole automaticamente para prevenir DCE.
     * 
     * Exemplo:
     * <code>
     * // ✅ CORRETO - Com Supplier
     * var result = Benchmark.run(() -> {
     *     int sum = 0;
     *     for (int i = 0; i < 1000; i++) {
     *         sum += i * i;
     *     }
     *     return sum;  // ← Retorna valor, Blackhole previne DCE
     * });
     * 
     * // ❌ EVITE - Com Runnable (pode ter DCE)
     * var result = Benchmark.run(() -> {
     *     int sum = 0;
     *     for (int i = 0; i < 1000; i++) {
     *         sum += i * i;  // ← Sem uso, pode ser otimizado!
     *     }
     * });
     * </code>
     * 
     * @param action Supplier que retorna resultado a ser medido
     * @param config Configuração (null = BenchmarkConfig.DEFAULT)
     * @param <T> Tipo do retorno
     * @return BenchmarkResult com todas as métricas coletadas
     */
    public static <T> BenchmarkResult Run(Supplier<T> action, BenchmarkConfig config) {
        BenchmarkConfig finalConfig = config != null ? config : BenchmarkConfig.DEFAULT;
        Blackhole bh = new Blackhole();
        
        // Wrapper que consome resultado com Blackhole
        Runnable wrappedAction = () -> {
            T result = action.get();
            bh.consume(result);
        };
        
        // Usa forking quando forks > 1
        return executeWithForking(wrappedAction, finalConfig);
    }

    /**
     * Executa benchmark com Supplier (configuração padrão).
     * 
     * @param action Supplier que retorna resultado a ser medido
     * @param <T> Tipo do retorno
     * @return BenchmarkResult com todas as métricas coletadas
     */
    public static <T> BenchmarkResult Run(Supplier<T> action) {
        return Run(action, null);
    }

    /**
     * Executa benchmark rápido com Supplier.
     * 
     * @param action Supplier que retorna resultado
     * @param <T> Tipo do retorno
     * @return BenchmarkResult com métricas básicas
     */
    public static <T> BenchmarkResult RunFast(Supplier<T> action) {
        // FAST usa forks=1 para velocidade (sem overhead de forking)
        BenchmarkRunner runner = new BenchmarkRunner(BenchmarkConfig.FAST);
        Blackhole bh = new Blackhole();
        
        return runner.run(() -> {
            T result = action.get();
            bh.consume(result);
        });
    }

    /**
     * Executa benchmark com máxima precisão com Supplier.
     * 
     * @param action Supplier que retorna resultado
     * @param <T> Tipo do retorno
     * @return BenchmarkResult com máxima precisão
     */
    public static <T> BenchmarkResult RunPrecision(Supplier<T> action) {
        // HIGH_PRECISION usa forks=5 para máximo isolamento
        Blackhole bh = new Blackhole();
        
        Runnable wrappedAction = () -> {
            T result = action.get();
            bh.consume(result);
        };
        
        return executeWithForking(wrappedAction, BenchmarkConfig.HIGH_PRECISION);
    }
    
    /**
     * Compara estatisticamente dois resultados de benchmark.
     * 
     * Usa Teste t de Welch para determinar se a diferença entre os resultados
     * é significativa ou apenas ruído. Calcula também o tamanho do efeito (Cohen's d).
     * 
     * Interpretação:
     * - p-value < 0.05: Diferença significativa
     * - p-value < 0.01: Diferença muito significativa
     * - p-value >= 0.05: Não significativa
     * 
     * Cohen's d (tamanho do efeito):
     * - |d| < 0.2: Negligenciável
     * - 0.2 ≤ |d| < 0.5: Pequeno
     * - 0.5 ≤ |d| < 0.8: Médio
     * - |d| ≥ 0.8: Grande
     * 
     * Exemplo:
     * <code>
     * var result1 = Benchmark.run(() -> algoritmoAntigo());
     * var result2 = Benchmark.run(() -> algoritmoNovo());
     * 
     * var comparison = Benchmark.compare(result1, result2);
     * System.out.println("t = " + comparison.tValue);
     * System.out.println("p-value = " + comparison.pValue);
     * System.out.println("Cohen's d = " + comparison.effectSize);
     * System.out.println(comparison.interpretation);
     * </code>
     * 
     * @param resultA Primeiro resultado de benchmark
     * @param resultB Segundo resultado de benchmark
     * @return ComparisonResult com análise estatística
     */
    public static AdvancedStatistics.ComparisonResult compare(
            BenchmarkResult resultA, 
            BenchmarkResult resultB) {
        
        // Converter medições para List<Long>
        List<Long> samplesA = new ArrayList<>();
        List<Long> samplesB = new ArrayList<>();
        
        if (resultA.getAllMeasurements() != null) {
            for (long m : resultA.getAllMeasurements()) {
                samplesA.add(m);
            }
        }
        
        if (resultB.getAllMeasurements() != null) {
            for (long m : resultB.getAllMeasurements()) {
                samplesB.add(m);
            }
        }
        
        // Usar AdvancedStatistics para teste de Welch
        return AdvancedStatistics.welchTTest(samplesA, samplesB, 0.05);
    }
}
