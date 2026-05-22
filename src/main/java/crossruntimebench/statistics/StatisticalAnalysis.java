package crossruntimebench.statistics;

import crossruntimebench.config.BenchmarkConfig.OutlierFilter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Análise estatística completa para benchmarking profissional.
 * 
 * RESPONSABILIDADES:
 * 1. **Análise Descritiva**: Calcula média, mediana, desvio padrão, IC95%, CV%
 * 2. **Filtragem de Outliers**: Remove valores extremos (IQR, MAD, ZScore)
 * 3. **Interpretação**: Fornece conclusões baseadas em estatísticas
 * 
 * WORKFLOW TÍPICO:
 * 1. BenchmarkRunner executa N iterações → coleta tempos (ns)
 * 2. BenchmarkRunner chama filterOutliers() → remove ruído
 * 3. BenchmarkRunner chama analyzeMeasurements() → calcula estatísticas
 * 4. Usuário lê resultado com CV%, IC95%, interpretação
 * 
 * Equivalente ao StatisticalAnalysis.cs em C#.
 */
public class StatisticalAnalysis {
    
    // Valor t da distribuição t-Student para 95% com ∞ graus de liberdade
    private static final double T_DISTRIBUTION_95_PERCENT = 1.96;
    
    private final List<Long> measurements;
    private final double mean;
    private final double median;
    private final double stdDev;
    private final long min;
    private final long max;
    private final double cv;

    public StatisticalAnalysis(List<Long> measurements) {
        this.measurements = new ArrayList<>(measurements);
        this.mean = calculateMean();
        this.median = calculateMedian();
        this.stdDev = calculateStdDev();
        this.min = measurements.isEmpty() ? 0 : Collections.min(measurements);
        this.max = measurements.isEmpty() ? 0 : Collections.max(measurements);
        this.cv = calculateCV();
    }

    private double calculateMean() {
        if (measurements.isEmpty()) return 0.0;
        return measurements.stream().mapToLong(Long::longValue).average().orElse(0.0);
    }

    private double calculateMedian() {
        if (measurements.isEmpty()) return 0.0;
        
        List<Long> sorted = new ArrayList<>(measurements);
        Collections.sort(sorted);
        
        int n = sorted.size();
        if (n % 2 == 0) {
            return (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
        } else {
            return sorted.get(n / 2);
        }
    }

    private double calculateStdDev() {
        if (measurements.isEmpty() || measurements.size() < 2) return 0.0;
        
        double variance = measurements.stream()
            .mapToDouble(x -> Math.pow(x - mean, 2))
            .sum() / (measurements.size() - 1); // Sample standard deviation
        
        return Math.sqrt(variance);
    }

    private double calculateCV() {
        if (mean == 0) return Double.NaN;
        return (stdDev / mean) * 100.0; // Em porcentagem
    }

    public double getMean() { return mean; }
    public double getMedian() { return median; }
    public double getStdDev() { return stdDev; }
    public long getMin() { return min; }
    public long getMax() { return max; }
    public double getCoefficientOfVariation() { return cv; }
    public int getSampleCount() { return measurements.size(); }

    /**
     * Calcula intervalo de confiança de 95%.
     * 
     * IC = mean ± (t * SEM)
     * onde SEM = StdDev / sqrt(n)
     */
    public ConfidenceInterval getConfidenceInterval95() {
        if (measurements.size() < 2) {
            return new ConfidenceInterval(mean, mean);
        }
        
        double sem = stdDev / Math.sqrt(measurements.size());
        double tValue = getTValueStatic(measurements.size() - 1);
        double margin = tValue * sem;
        
        return new ConfidenceInterval(mean - margin, mean + margin);
    }

    /**
     * Obtém valor crítico t da distribuição t-Student para 95% de confiança.
     * Método tornou-se público para uso nos Runners (GAP-005 FIX).
     * 
     * @param degreesOfFreedom Graus de liberdade (n - 1)
     * @return valor t crítico para IC 95%
     */
    /**
     * GAP-001 FIX: Upgraded to 7-bucket t-table aligned with Node.js and actual t-distribution (95% two-tailed).
     */
    public static double getTValueStatic(int degreesOfFreedom) {
        // 7-bucket t-table for 95% CI (two-tailed). Aligned with Node.js and StatisticalAnalysis.cs.
        if (degreesOfFreedom < 5)  return 2.78;  // df 1-4:  t=2.776
        if (degreesOfFreedom < 10) return 2.57;  // df 5-9:  t=2.571 (df=5)
        if (degreesOfFreedom < 15) return 2.23;  // df 10-14: t=2.228 (df=10)
        if (degreesOfFreedom < 20) return 2.13;  // df 15-19: t=2.131 (df=15)
        if (degreesOfFreedom < 30) return 2.09;  // df 20-29: t=2.086 (df=20)
        if (degreesOfFreedom < 60) return 2.04;  // df 30-59: t=2.042 (df=30)
        if (degreesOfFreedom < 120) return 2.00; // df 60-119: t=2.000 (df=60)
        return T_DISTRIBUTION_95_PERCENT; // df >= 120: t≈1.96 (converges to normal)
    }

    @Override
    public String toString() {
        return String.format(
            "Statistics{mean=%.3fms, median=%.3fms, stdDev=%.3fms, CV=%.2f%%}",
            mean / 1_000_000, median / 1_000_000, stdDev / 1_000_000, cv
        );
    }
    
    // ==================== MÉTODOS ESTÁTICOS (equivalente C#) ====================
    
    /**
     * Calcula estatísticas descritivas completas de um conjunto de medições.
     * 
     * CÁLCULOS INCLUSOS:
     * - **Mean (μ)**: Média aritmética — centro de distribuição
     * - **Median**: Valor central — resistente a outliers
     * - **StdDev (σ)**: Desvio padrão — mede dispersão
     * - **CV% (Coef. Variação)**: (σ / μ) × 100 — confiabilidade relativa
     * - **Q1, Q3, IQR**: Quartis — resistentes a outliers
     * - **IC95% (Intervalo de Confiança)**: [lower, upper] — onde está μ (95% confiança)
     * 
     * @param measurements Array de medições em nanosegundos
     * @return StatisticalResult com todas as estatísticas calculadas
     * @throws IllegalArgumentException Se array está vazio
     */
    public static StatisticalResult analyzeMeasurements(double[] measurements) {
        if (measurements.length == 0) {
            throw new IllegalArgumentException("Pelo menos uma medição é necessária");
        }
        
        double[] sorted = Arrays.copyOf(measurements, measurements.length);
        Arrays.sort(sorted);
        
        int n = sorted.length;
        double mean = Arrays.stream(sorted).average().orElse(0.0);
        
        // Sample variance: divisor = N-1 (Bessel correction)
        double variance = Arrays.stream(sorted)
            .map(x -> Math.pow(x - mean, 2))
            .sum() / (n - 1);
        double standardDeviation = Math.sqrt(variance);
        
        double median = calculateMedianStatic(sorted);
        double q1 = calculatePercentile(sorted, 25);
        double q3 = calculatePercentile(sorted, 75);
        double iqr = q3 - q1;
        double coefficientOfVariation = (standardDeviation / mean) * 100.0;
        
        // Erro padrão da média (SEM): σ / √n
        double standardErrorMean = standardDeviation / Math.sqrt(n);
        
        // Intervalo de Confiança 95% via distribuição t
        double tValue = getTValueStatic(n - 1);
        double marginOfError = tValue * standardErrorMean;
        ConfidenceInterval confidenceInterval = new ConfidenceInterval(
            mean - marginOfError, 
            mean + marginOfError
        );
        
        // Erro Relativo Marginal (RME): % de incerteza
        double relativeMarginalError = (marginOfError / mean) * 100.0;
        
        double minimum = sorted[0];
        double maximum = sorted[n - 1];
        
        return new StatisticalResult(
            n, mean, median, standardDeviation, variance,
            q1, q3, iqr, coefficientOfVariation, standardErrorMean,
            confidenceInterval, relativeMarginalError, minimum, maximum
        );
    }
    
    /**
     * Remove outliers (valores extremos que distorcem análise).
     * 
     * MÉTODOS DISPONÍVEIS:
     * - **IQR (Interquartile Range)** — RECOMENDADO, padrão
     * - **MAD (Median Absolute Deviation)** — Alternativa robusta
     * - **ZSCORE (Modified Z-Score)** — Para distribuições normais
     * - **NONE** — Sem filtragem
     * 
     * @param measurements Array de medições
     * @param method Método de detecção de outliers
     * @return OutlierFilterResult com medições filtradas
     */
    public static OutlierFilterResult filterOutliers(double[] measurements, OutlierFilter method) {
        if (measurements.length < 3) {
            return new OutlierFilterResult(measurements, new double[0], method);
        }
        
        switch (method) {
            case IQR:
                return filterOutliersIQR(measurements);
            case MAD:
                return filterOutliersMAD(measurements);
            case ZSCORE:
                return filterOutliersZScore(measurements);
            case NONE:
            default:
                return new OutlierFilterResult(measurements, new double[0], method);
        }
    }
    
    /**
     * Filtro IQR (Interquartile Range) — Método robusto recomendado.
     */
    private static OutlierFilterResult filterOutliersIQR(double[] measurements) {
        double[] sorted = Arrays.copyOf(measurements, measurements.length);
        Arrays.sort(sorted);
        
        double q1 = calculatePercentile(sorted, 25);
        double q3 = calculatePercentile(sorted, 75);
        double iqr = q3 - q1;
        double lowerFence = q1 - 1.5 * iqr;
        double upperFence = q3 + 1.5 * iqr;
        
        List<Double> filtered = new ArrayList<>();
        List<Double> outliers = new ArrayList<>();
        
        for (double value : measurements) {
            if (value >= lowerFence && value <= upperFence) {
                filtered.add(value);
            } else {
                outliers.add(value);
            }
        }
        
        return new OutlierFilterResult(
            filtered.stream().mapToDouble(Double::doubleValue).toArray(),
            outliers.stream().mapToDouble(Double::doubleValue).toArray(),
            OutlierFilter.IQR
        );
    }
    
    /**
     * Filtro MAD (Median Absolute Deviation) — Alternativa robusta ao IQR.
     */
    private static OutlierFilterResult filterOutliersMAD(double[] measurements) {
        double median = calculateMedianStatic(measurements);
        double[] deviations = Arrays.stream(measurements)
            .map(x -> Math.abs(x - median))
            .toArray();
        double mad = calculateMedianStatic(deviations);
        
        double k = 3.0; // Multiplicador padrão
        double threshold = k * mad;
        
        List<Double> filtered = new ArrayList<>();
        List<Double> outliers = new ArrayList<>();
        
        for (double value : measurements) {
            if (Math.abs(value - median) <= threshold) {
                filtered.add(value);
            } else {
                outliers.add(value);
            }
        }
        
        return new OutlierFilterResult(
            filtered.stream().mapToDouble(Double::doubleValue).toArray(),
            outliers.stream().mapToDouble(Double::doubleValue).toArray(),
            OutlierFilter.MAD
        );
    }
    
    /**
     * Filtro ZScore (Modified Z-Score) — Para distribuições normais.
     */
    private static OutlierFilterResult filterOutliersZScore(double[] measurements) {
        double median = calculateMedianStatic(measurements);
        double[] deviations = Arrays.stream(measurements)
            .map(x -> Math.abs(x - median))
            .toArray();
        double mad = calculateMedianStatic(deviations);
        
        double factor = 0.6745;
        double threshold = 3.5;
        
        List<Double> filtered = new ArrayList<>();
        List<Double> outliers = new ArrayList<>();
        
        for (double value : measurements) {
            double modifiedZScore = factor * (value - median) / mad;
            if (Math.abs(modifiedZScore) <= threshold) {
                filtered.add(value);
            } else {
                outliers.add(value);
            }
        }
        
        return new OutlierFilterResult(
            filtered.stream().mapToDouble(Double::doubleValue).toArray(),
            outliers.stream().mapToDouble(Double::doubleValue).toArray(),
            OutlierFilter.ZSCORE
        );
    }
    
    /**
     * Calcula a mediana de um array.
     */
    private static double calculateMedianStatic(double[] array) {
        double[] sorted = Arrays.copyOf(array, array.length);
        Arrays.sort(sorted);
        int n = sorted.length;
        if (n == 0) return 0.0;
        return n % 2 == 0
            ? (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
            : sorted[n / 2];
    }
    
    /**
     * Calcula um percentil específico via interpolação linear.
     */
    private static double calculatePercentile(double[] sortedArray, double percentile) {
        double rank = percentile / 100.0 * (sortedArray.length - 1);
        int lowerIndex = (int) Math.floor(rank);
        int upperIndex = (int) Math.ceil(rank);
        
        if (lowerIndex == upperIndex) {
            return sortedArray[lowerIndex];
        }
        
        double weight = rank - lowerIndex;
        return sortedArray[lowerIndex] * (1 - weight) + sortedArray[upperIndex] * weight;
    }
    
    /**
     * Verifica se sistema atingiu estabilidade (usado por WarmupManager).
     * 
     * CRITÉRIO: CV% ≤ TargetCV
     * 
     * @param recentMeasurements Medições recentes
     * @param targetCV CV% alvo (típico 5.0)
     * @return true se sistema está estável
     */
    public static boolean isSystemStable(double[] recentMeasurements, double targetCV) {
        if (recentMeasurements.length < 5) return false;
        
        StatisticalResult stats = analyzeMeasurements(recentMeasurements);
        return stats.getCoefficientOfVariation() <= targetCV;
    }
}
