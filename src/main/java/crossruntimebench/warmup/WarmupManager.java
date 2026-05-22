package crossruntimebench.warmup;

import crossruntimebench.config.BenchmarkConfig;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Gerenciador de warmup que orquestra a preparação do sistema antes do benchmark.
 * 
 * Oferece dois modos:
 * - Warmup adaptativo: Usa detecção de estabilidade via CV% (Coefficient of Variation)
 * - Warmup fixo: Executa número fixo de iterações
 * 
 * Equivalente ao WarmupManager.cs do projeto C#.
 */
public class WarmupManager {
    
    private final BenchmarkConfig config;
    private final CoefficientOfVariationDetector stabilityDetector;
    
    // FIX-WARMUP: Número mínimo de iterações antes de verificar estabilidade.
    // JVM usa Tiered Compilation (C1 quickcompile → C2 optimized após ~200-10000 invocações).
    // Sem esse piso, a detecção de estabilidade podia declarar "estável" em 10-25 iterações,
    // quando o JIT C2 ainda não compilou hot methods — causando drift durante medição.
    // FIX V-4: Valor 500 (era 50) garante que C2 já compilou hot methods, alinhado com C# e Node.
    private static final int MIN_WARMUP_BEFORE_STABILITY_CHECK = 500;
    
    public WarmupManager(BenchmarkConfig config) {
        this.config = config;
        this.stabilityDetector = new CoefficientOfVariationDetector(
            config.getCvTargetPercent(),
            config.getCvStabilityWindow()
        );
    }
    
    /**
     * Executa warmup adaptativo que termina quando o sistema fica estável.
     * 
     * @param action Código a ser aquecido
     * @return WarmupResult com informações sobre o warmup executado
     */
    public WarmupResult executeAdaptiveWarmup(Runnable action) {
        List<Long> measurements = new ArrayList<>();
        
        if (!config.isAdaptiveWarmup()) {
            return executeFixedWarmupWithResult(action);
        }
        
        // Reset do detector para nova execução
        stabilityDetector.reset();
        
        // Limpa estado inicial
        cleanState();
        
        // Executa warmup adaptativo até estabilidade
        boolean isStable = false;
        int iterationsExecuted = 0;
        int maxIterations = config.getWarmupIterations();
        long warmupTimeout = config.getWarmupTimeoutMs();
        long warmupStartTime = System.currentTimeMillis();
        
        while (!isStable && iterationsExecuted < maxIterations) {
            // Verificar timeout
            long elapsedTime = System.currentTimeMillis() - warmupStartTime;
            if (elapsedTime > warmupTimeout) {
                break;  // Warmup atingiu timeout máximo
            }
            
            long startTime = System.nanoTime();
            action.run();
            long elapsed = System.nanoTime() - startTime;
            
            measurements.add(elapsed);
            iterationsExecuted++;
            
            // FIX-WARMUP: Só verificar estabilidade APÓS MIN_WARMUP_BEFORE_STABILITY_CHECK.
            // Antes disso, JIT C2 pode não ter compilado hot methods, e detecção precoce
            // de estabilidade causava medições com drift. Alinhado com C# e Node.
            if (iterationsExecuted >= MIN_WARMUP_BEFORE_STABILITY_CHECK && iterationsExecuted % 5 == 0) {
                isStable = stabilityDetector.isStable(elapsed);
            }
            
            // Limpeza periódica (a cada 10 iterações)
            if (iterationsExecuted % 10 == 0) {
                cleanState();
            }
        }
        
        long totalElapsedMs = System.currentTimeMillis() - warmupStartTime;
        double finalCv = measurements.size() >= config.getCvStabilityWindow() 
            ? stabilityDetector.getCurrentCV() 
            : Double.MAX_VALUE;
        
        return new WarmupResult(
            iterationsExecuted,
            Duration.ofMillis(totalElapsedMs),
            isStable,
            finalCv < Double.MAX_VALUE ? finalCv : null
        );
    }
    
    /**
     * Executa warmup fixo com número pré-determinado de iterações.
     * 
     * @param action Código a ser aquecido
     * @return WarmupResult com informações sobre o warmup executado
     */
    private WarmupResult executeFixedWarmupWithResult(Runnable action) {
        int iterations = config.getWarmupIterations();
        long warmupStartTime = System.currentTimeMillis();
        
        // Limpa estado inicial
        cleanState();
        
        // Executa iterações fixas
        for (int i = 0; i < iterations; i++) {
            action.run();
            
            // Limpeza periódica
            if ((i + 1) % 20 == 0) {
                cleanState();
            }
        }
        
        long totalElapsedMs = System.currentTimeMillis() - warmupStartTime;
        
        return new WarmupResult(
            iterations,
            Duration.ofMillis(totalElapsedMs),
            false,  // Warmup fixo não detecta estabilidade
            null
        );
    }
    
    /**
     * Executa warmup fixo com número pré-determinado de iterações.
     * Mantido para compatibilidade retroativa.
     * 
     * @param action Código a ser aquecido
     * @return Lista com os tempos (em ns) de cada iteração
     * @deprecated Use executeAdaptiveWarmup() que retorna WarmupResult
     */
    @Deprecated
    public List<Long> executeFixedWarmup(Runnable action) {
        List<Long> measurements = new ArrayList<>();
        int iterations = config.getWarmupIterations();
        
        // Limpa estado inicial
        cleanState();
        
        // Executa iterações fixas
        for (int i = 0; i < iterations; i++) {
            long startTime = System.nanoTime();
            action.run();
            long elapsed = System.nanoTime() - startTime;
            
            measurements.add(elapsed);
            
            // Limpeza periódica
            if ((i + 1) % 20 == 0) {
                cleanState();
            }
        }
        
        return measurements;
    }
    
    /**
     * Limpa estado do sistema para próxima fase.
     * Força coleta de lixo e aguarda estabilização.
     */
    public void cleanState() {
        if (config.isForceGc()) {
            System.gc();
            
            // Aguarda para GC terminar
            try {
                Thread.sleep(config.getGcWaitTimeMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
    
    /**
     * Obtém o CV% atual do sistema
     */
    public double getCurrentCv() {
        return stabilityDetector.getCurrentCV();
    }
    
    /**
     * Obtém a média atual das medições
     */
    public double getCurrentMean() {
        return stabilityDetector.getCurrentMean();
    }
}
