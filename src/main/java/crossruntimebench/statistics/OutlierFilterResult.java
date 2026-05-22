package crossruntimebench.statistics;

import crossruntimebench.config.BenchmarkConfig.OutlierFilter;

/**
 * Resultado da filtragem de outliers.
 * 
 * CAMPOS:
 * - filteredMeasurements: Valores depois de remover outliers (use para análise)
 * - removedOutliers: Valores que foram classificados como outliers
 * - method: Qual método foi usado (IQR, MAD, ZSCORE, NONE)
 * 
 * PROPRIEDADES CALCULADAS:
 * - filteredCount: Quantos valores restaram
 * - outliersCount: Quantos foram removidos
 * - outlierPercentage: % de outliers (típico 5-10%)
 * 
 * EXEMPLO:
 * &lt;code&gt;
 * OutlierFilterResult filtered = StatisticalAnalysis.filterOutliers(measurements, OutlierFilter.IQR);
 * System.out.printf("Outliers: %d/%d%n", filtered.getOutliersCount(), 
 *     filtered.getFilteredCount() + filtered.getOutliersCount());
 * System.out.printf("%.1f%% foram picos de GC/context-switch%n", filtered.getOutlierPercentage());
 * 
 * // Usar filtered para análise posterior
 * StatisticalResult stats = StatisticalAnalysis.analyzeMeasurements(filtered.getFilteredMeasurements());
 * &lt;/code&gt;
 * 
 * Equivalente ao OutlierFilterResult record em C#.
 */
public class OutlierFilterResult {
    private final double[] filteredMeasurements;
    private final double[] removedOutliers;
    private final OutlierFilter method;

    public OutlierFilterResult(double[] filteredMeasurements, double[] removedOutliers, OutlierFilter method) {
        this.filteredMeasurements = filteredMeasurements;
        this.removedOutliers = removedOutliers;
        this.method = method;
    }

    public double[] getFilteredMeasurements() { return filteredMeasurements; }
    public double[] getRemovedOutliers() { return removedOutliers; }
    public OutlierFilter getMethod() { return method; }

    /**
     * Quantos valores permanecem após filtragem.
     */
    public int getFilteredCount() {
        return filteredMeasurements.length;
    }

    /**
     * Quantos valores foram considerados outliers (removidos).
     */
    public int getOutliersCount() {
        return removedOutliers.length;
    }

    /**
     * Percentual de outliers detectados (típico 5-10%).
     */
    public double getOutlierPercentage() {
        int total = filteredMeasurements.length + removedOutliers.length;
        if (total == 0) return 0.0;
        return (removedOutliers.length / (double) total) * 100.0;
    }

    @Override
    public String toString() {
        return String.format(
            "OutlierFilterResult{method=%s, filtered=%d, outliers=%d (%.1f%%)}",
            method, getFilteredCount(), getOutliersCount(), getOutlierPercentage()
        );
    }
}
