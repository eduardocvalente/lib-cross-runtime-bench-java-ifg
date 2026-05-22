package crossruntimebench.statistics;

/**
 * Resultado completo da análise estatística de um conjunto de medições.
 * 
 * CONVENÇÃO DE NOMES:
 * - standardDeviation = desvio padrão (σ)
 * - standardErrorMean = erro padrão da média (SEM)
 * - coefficientOfVariation = CV% (confiabilidade relativa)
 * - confidenceInterval95 = IC95% via t-distribution
 * - relativeMarginalError = % de incerteza em torno da média
 * 
 * INTERPRETAÇÃO PRÁTICA:
 * &lt;code&gt;
 * var result = StatisticalAnalysis.analyzeMeasurements(measurements);
 * 
 * // Precisão?
 * if (result.getCoefficientOfVariation() &lt; 5)
 *     System.out.println("✓ Resultado preciso");
 * else
 *     System.out.println("⚠️  Variação alta, considere mais iterações");
 * 
 * // Qual é a verdadeira média (95% de confiança)?
 * System.out.printf("μ = %.0fns%n", result.getMean());
 * System.out.printf("95%% você está aqui: [%.0f, %.0f]ns%n", 
 *     result.getConfidenceInterval95().getLower(),
 *     result.getConfidenceInterval95().getUpper());
 * &lt;/code&gt;
 * 
 * Equivalente ao StatisticalResult record em C#.
 */
public class StatisticalResult {
    private final int sampleCount;
    private final double mean;
    private final double median;
    private final double standardDeviation;
    private final double variance;
    private final double q1;
    private final double q3;
    private final double iqr;
    private final double coefficientOfVariation;
    private final double standardErrorMean;
    private final ConfidenceInterval confidenceInterval95;
    private final double relativeMarginalError;
    private final double minimum;
    private final double maximum;

    public StatisticalResult(
            int sampleCount,
            double mean,
            double median,
            double standardDeviation,
            double variance,
            double q1,
            double q3,
            double iqr,
            double coefficientOfVariation,
            double standardErrorMean,
            ConfidenceInterval confidenceInterval95,
            double relativeMarginalError,
            double minimum,
            double maximum) {
        this.sampleCount = sampleCount;
        this.mean = mean;
        this.median = median;
        this.standardDeviation = standardDeviation;
        this.variance = variance;
        this.q1 = q1;
        this.q3 = q3;
        this.iqr = iqr;
        this.coefficientOfVariation = coefficientOfVariation;
        this.standardErrorMean = standardErrorMean;
        this.confidenceInterval95 = confidenceInterval95;
        this.relativeMarginalError = relativeMarginalError;
        this.minimum = minimum;
        this.maximum = maximum;
    }

    // Getters
    public int getSampleCount() { return sampleCount; }
    public double getMean() { return mean; }
    public double getMedian() { return median; }
    public double getStandardDeviation() { return standardDeviation; }
    public double getVariance() { return variance; }
    public double getQ1() { return q1; }
    public double getQ3() { return q3; }
    public double getIQR() { return iqr; }
    public double getCoefficientOfVariation() { return coefficientOfVariation; }
    public double getStandardErrorMean() { return standardErrorMean; }
    public ConfidenceInterval getConfidenceInterval95() { return confidenceInterval95; }
    public double getRelativeMarginalError() { return relativeMarginalError; }
    public double getMinimum() { return minimum; }
    public double getMaximum() { return maximum; }

    @Override
    public String toString() {
        return String.format(
            "Mean: %.2fns ± %.2fns%n" +
            "Median: %.2fns%n" +
            "CI 95%%: [%.2f, %.2f]ns%n" +
            "CV: %.2f%%%n" +
            "RME: %.2f%%%n" +
            "Samples: %d%n" +
            "Range: [%.2f, %.2f]ns",
            mean, standardDeviation,
            median,
            confidenceInterval95.getLower(), confidenceInterval95.getUpper(),
            coefficientOfVariation,
            relativeMarginalError,
            sampleCount,
            minimum, maximum
        );
    }
}
