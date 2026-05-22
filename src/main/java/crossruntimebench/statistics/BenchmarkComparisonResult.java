package crossruntimebench.statistics;

/**
 * Resultado de comparação entre dois conjuntos de benchmarks.
 * 
 * WORKFLOW:
 * 1. Coleta "antes" e "depois" (ou baseline vs candidato)
 * 2. Executa teste estatístico
 * 3. Retorna resumo com recomendação
 * 
 * EXEMPLO:
 * &lt;code&gt;
 * double[] beforeOptimization = benchmark1.getAllMeasurements();
 * double[] afterOptimization = benchmark2.getAllMeasurements();
 * 
 * BenchmarkComparisonResult comparison = AdvancedStatisticalTests.compareBenchmarks(
 *     beforeOptimization, afterOptimization);
 * 
 * System.out.printf("Performance: %+.1f%%%n", comparison.getPerformanceChange());
 * System.out.println(comparison.getComparisonSummary());
 * &lt;/code&gt;
 * 
 * Equivalente ao BenchmarkComparisonResult record em C#.
 */
public class BenchmarkComparisonResult {
    private final StatisticalResult baselineStats;
    private final StatisticalResult comparisonStats;
    private final StatisticalTestResult statisticalTest;
    private final double performanceChange;
    private final String comparisonSummary;

    public BenchmarkComparisonResult(
            StatisticalResult baselineStats,
            StatisticalResult comparisonStats,
            StatisticalTestResult statisticalTest,
            double performanceChange,
            String comparisonSummary) {
        this.baselineStats = baselineStats;
        this.comparisonStats = comparisonStats;
        this.statisticalTest = statisticalTest;
        this.performanceChange = performanceChange;
        this.comparisonSummary = comparisonSummary;
    }

    // Getters
    public StatisticalResult getBaselineStats() { return baselineStats; }
    public StatisticalResult getComparisonStats() { return comparisonStats; }
    public StatisticalTestResult getStatisticalTest() { return statisticalTest; }
    public double getPerformanceChange() { return performanceChange; }
    public String getComparisonSummary() { return comparisonSummary; }

    /**
     * Retorna true se a melhoria de performance é estatisticamente significativa.
     */
    public boolean isSignificantImprovement() {
        return statisticalTest.isSignificant() && performanceChange < 0;
    }

    /**
     * Retorna true se a regressão de performance é estatisticamente significativa.
     */
    public boolean isSignificantRegression() {
        return statisticalTest.isSignificant() && performanceChange > 0;
    }

    @Override
    public String toString() {
        String direction = performanceChange < 0 ? "mais rápido" : "mais lento";
        return String.format(
            "=== Comparação de Benchmarks ===%n" +
            "Baseline: %.3f ms%n" +
            "Comparação: %.3f ms%n" +
            "Mudança: %+.1f%% (%s)%n" +
            "Significativo: %s%n" +
            "Efeito: %s%n" +
            "%s",
            baselineStats.getMean() / 1_000_000.0,
            comparisonStats.getMean() / 1_000_000.0,
            performanceChange, direction,
            statisticalTest.isSignificant() ? "SIM" : "NÃO",
            statisticalTest.getEffectSizeCategory(),
            comparisonSummary
        );
    }
}
