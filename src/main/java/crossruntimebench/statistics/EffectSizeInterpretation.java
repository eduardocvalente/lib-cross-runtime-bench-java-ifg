package crossruntimebench.statistics;

/**
 * Interpretação do tamanho de efeito (Cohen's d).
 * 
 * REFERÊNCIA:
 * - NEGLIGIBLE: |d| &lt; 0.2 (muito pequeno, pode ignorar)
 * - SMALL: 0.2 ≤ |d| &lt; 0.5 (pequeno mas perceptível)
 * - MEDIUM: 0.5 ≤ |d| &lt; 0.8 (moderado, importante)
 * - LARGE: |d| ≥ 0.8 (grande, deve otimizar)
 * 
 * Equivalente ao EffectSizeInterpretation enum em C#.
 */
public enum EffectSizeInterpretation {
    /**
     * Diferença negligenciável (|d| &lt; 0.2)
     */
    NEGLIGIBLE("Negligenciável", 0.0, 0.2),
    
    /**
     * Diferença pequena (0.2 ≤ |d| &lt; 0.5)
     */
    SMALL("Pequena", 0.2, 0.5),
    
    /**
     * Diferença média (0.5 ≤ |d| &lt; 0.8)
     */
    MEDIUM("Média", 0.5, 0.8),
    
    /**
     * Diferença grande (|d| ≥ 0.8)
     */
    LARGE("Grande", 0.8, Double.MAX_VALUE);

    private final String description;
    private final double minThreshold;
    private final double maxThreshold;

    EffectSizeInterpretation(String description, double minThreshold, double maxThreshold) {
        this.description = description;
        this.minThreshold = minThreshold;
        this.maxThreshold = maxThreshold;
    }

    public String getDescription() { return description; }
    public double getMinThreshold() { return minThreshold; }
    public double getMaxThreshold() { return maxThreshold; }

    /**
     * Interpreta o valor absoluto de Cohen's d.
     */
    public static EffectSizeInterpretation fromCohensD(double cohensD) {
        double absD = Math.abs(cohensD);
        if (absD < 0.2) return NEGLIGIBLE;
        if (absD < 0.5) return SMALL;
        if (absD < 0.8) return MEDIUM;
        return LARGE;
    }

    @Override
    public String toString() {
        return description;
    }
}
