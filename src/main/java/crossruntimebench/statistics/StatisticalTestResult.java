package crossruntimebench.statistics;

/**
 * Resultado de teste de significância estatística.
 * 
 * CAMPOS PRINCIPAIS:
 * - pValue: Probabilidade de observar diferença se nenhuma diferença realmente existe (&lt; 0.05 = significativo)
 * - isSignificant: pValue &lt; α (0.05 padrão)
 * - effectSize: Cohen's d — magnitude da diferença (0.2=small, 0.5=medium, 0.8=large)
 * - interpretation: Resumo em linguagem natural
 * 
 * CASO DE USO:
 * &lt;code&gt;
 * StatisticalTestResult test = AdvancedStatistics.welchTTest(algo1Results, algo2Results, 0.05);
 * 
 * if (test.isSignificant() &amp;&amp; test.getEffectSize() &gt; 0.2) {
 *     System.out.println("✓ Diferença real detectada");
 *     System.out.println("Tamanho: " + test.getEffectSizeCategory());
 *     System.out.println(test.getInterpretation());
 * }
 * &lt;/code&gt;
 * 
 * Equivalente ao StatisticalTestResult record em C#.
 */
public class StatisticalTestResult {
    private final double pValue;
    private final double tStatistic;
    private final double degreesOfFreedom;
    private final boolean isSignificant;
    private final double effectSize;
    private final EffectSizeInterpretation effectSizeCategory;
    private final StatisticalTestMethod method;
    private final String interpretation;

    public StatisticalTestResult(
            double pValue,
            double tStatistic,
            double degreesOfFreedom,
            boolean isSignificant,
            double effectSize,
            EffectSizeInterpretation effectSizeCategory,
            StatisticalTestMethod method,
            String interpretation) {
        this.pValue = pValue;
        this.tStatistic = tStatistic;
        this.degreesOfFreedom = degreesOfFreedom;
        this.isSignificant = isSignificant;
        this.effectSize = effectSize;
        this.effectSizeCategory = effectSizeCategory;
        this.method = method;
        this.interpretation = interpretation;
    }

    // Getters
    public double getPValue() { return pValue; }
    public double getTStatistic() { return tStatistic; }
    public double getDegreesOfFreedom() { return degreesOfFreedom; }
    public boolean isSignificant() { return isSignificant; }
    public double getEffectSize() { return effectSize; }
    public EffectSizeInterpretation getEffectSizeCategory() { return effectSizeCategory; }
    public StatisticalTestMethod getMethod() { return method; }
    public String getInterpretation() { return interpretation; }

    @Override
    public String toString() {
        return String.format(
            "StatisticalTestResult{method=%s, t=%.3f, df=%.1f, p=%.4f, significant=%s, d=%.3f (%s)}%n%s",
            method, tStatistic, degreesOfFreedom, pValue, 
            isSignificant ? "YES" : "NO", 
            effectSize, effectSizeCategory,
            interpretation
        );
    }
}
