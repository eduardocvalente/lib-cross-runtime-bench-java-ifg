package crossruntimebench.warmup;

import java.time.Duration;

/**
 * Resultado de uma execução de warmup.
 * 
 * Contém informações sobre:
 * - Número de iterações executadas
 * - Tempo total de warmup
 * - Se o sistema atingiu estabilidade
 * - Coeficiente de Variação final (CV%)
 * 
 * Equivalente ao WarmupResult.cs do projeto C#.
 */
public class WarmupResult {
    
    private int iterationCount;
    private Duration elapsedTime;
    private boolean isStable;
    private Double finalCoefficientOfVariation;
    
    /**
     * Construtor padrão.
     */
    public WarmupResult() {
        this.iterationCount = 0;
        this.elapsedTime = Duration.ZERO;
        this.isStable = false;
        this.finalCoefficientOfVariation = null;
    }
    
    /**
     * Construtor completo.
     */
    public WarmupResult(int iterationCount, Duration elapsedTime, boolean isStable, Double finalCoefficientOfVariation) {
        this.iterationCount = iterationCount;
        this.elapsedTime = elapsedTime;
        this.isStable = isStable;
        this.finalCoefficientOfVariation = finalCoefficientOfVariation;
    }
    
    // ==================== Getters / Setters ====================
    
    public int getIterationCount() {
        return iterationCount;
    }
    
    public void setIterationCount(int iterationCount) {
        this.iterationCount = iterationCount;
    }
    
    public Duration getElapsedTime() {
        return elapsedTime;
    }
    
    public void setElapsedTime(Duration elapsedTime) {
        this.elapsedTime = elapsedTime;
    }
    
    public boolean isStable() {
        return isStable;
    }
    
    public void setStable(boolean stable) {
        isStable = stable;
    }
    
    public Double getFinalCoefficientOfVariation() {
        return finalCoefficientOfVariation;
    }
    
    public void setFinalCoefficientOfVariation(Double finalCoefficientOfVariation) {
        this.finalCoefficientOfVariation = finalCoefficientOfVariation;
    }
    
    @Override
    public String toString() {
        String cvStr = finalCoefficientOfVariation != null 
            ? String.format("%.2f%%", finalCoefficientOfVariation) 
            : "N/A";
        String stabilityStr = isStable ? "✓ Stable" : "⚠ Unstable";
        
        return String.format("Warmup: %d iterations in %dms [%s, CV=%s]",
            iterationCount,
            elapsedTime.toMillis(),
            stabilityStr,
            cvStr);
    }
}
