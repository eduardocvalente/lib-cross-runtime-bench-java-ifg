package crossruntimebench.statistics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Métodos estatísticos avançados para análise de benchmarks.
 * 
 * Documentação (Cap 07): Testes de Significância Estatística
 * ============================================================
 * 
 * Quando comparar dois benchmarks, precisa-se saber se a diferença observada
 * é estatisticamente significativa ou apenas ruído.
 * 
 * Testes implementados:
 * 1. Teste t de Welch: Para comparação de médias entre duas amostras
 * 2. Tamanho de Efeito (Cohen's d): Magnitude da diferença
 * 3. P-value: Probabilidade da diferença ocorrer por acaso
 * 4. Poder estatístico: Ability de detectar diferenças reais
 * 
 * Equivalente ao AdvancedStatistics.cs em C#.
 */
public class AdvancedStatistics {
    
    /**
     * Resultado de comparação estatística entre dois benchmarks.
     * @deprecated Use StatisticalTestResult para novo código
     */
    @Deprecated
    public static class ComparisonResult {
        public final double tValue;
        public final int degreesOfFreedom;
        public final double pValue;
        public final double effectSize; // Cohen's d
        public final boolean isSignificant;
        public final String interpretation;
        
        public ComparisonResult(double tValue, int df, double pValue, 
                               double effectSize, boolean isSignificant, 
                               String interpretation) {
            this.tValue = tValue;
            this.degreesOfFreedom = df;
            this.pValue = pValue;
            this.effectSize = effectSize;
            this.isSignificant = isSignificant;
            this.interpretation = interpretation;
        }
        
        @Override
        public String toString() {
            return String.format(
                "t=%.3f, df=%d, p=%.4f, d=%.3f, Significant=%s\n%s",
                tValue, degreesOfFreedom, pValue, effectSize, isSignificant, interpretation
            );
        }
    }
    
    /**
     * Teste t de Welch para comparação de duas amostras independentes.
     * 
     * Não assume variâncias iguais (mais robusto que t-test padrão).
     * 
     * Hipótese:
     *   H0 (nula): mean1 = mean2
     *   H1 (alternativa): mean1 ≠ mean2
     * 
     * Retorna:
     *   p-value &lt; 0.05: Diferença significativa (95% confiança)
     *   p-value &lt; 0.01: Diferença muito significativa (99% confiança)
     * 
     * @deprecated Use welchTTestFull para retornar StatisticalTestResult
     */
    @Deprecated
    public static ComparisonResult welchTTest(List<Long> sample1, List<Long> sample2,
                                              double significanceLevel) {
        // Validação
        if (sample1.isEmpty() || sample2.isEmpty()) {
            throw new IllegalArgumentException("Amostras devem ter pelo menos 1 elemento");
        }
        
        // Calcular estatísticas
        double mean1 = calculateMean(sample1);
        double mean2 = calculateMean(sample2);
        double var1 = calculateVariance(sample1);
        double var2 = calculateVariance(sample2);
        int n1 = sample1.size();
        int n2 = sample2.size();
        
        // t = (mean1 - mean2) / sqrt(var1/n1 + var2/n2)
        double standardError = Math.sqrt(var1 / n1 + var2 / n2);
        double tValue = (mean1 - mean2) / standardError;
        
        // Graus de liberdade (aproximação de Welch)
        double numerator = Math.pow(var1 / n1 + var2 / n2, 2);
        double denominator = Math.pow(var1, 2) / (n1 * n1 * (n1 - 1)) +
                            Math.pow(var2, 2) / (n2 * n2 * (n2 - 1));
        int df = (int) Math.round(numerator / denominator);
        
        // P-value (two-tailed)
        double pValue = calculateTTestPValue(Math.abs(tValue), df);
        
        // Cohen's d (tamanho do efeito)
        double effectSize = cohensD(mean1, mean2, var1, var2, n1, n2);
        
        // Interpretação
        boolean isSignificant = pValue < significanceLevel;
        String interpretation = interpretResults(pValue, effectSize, isSignificant);
        
        return new ComparisonResult(tValue, df, pValue, effectSize, isSignificant, interpretation);
    }
    
    /**
     * Teste t de Welch completo retornando StatisticalTestResult.
     * 
     * QUANDO USAR:
     * - Comparing dois algoritmos / configs diferentes
     * - Esperado: variâncias diferentes entre amostras (Welch é robusto)
     * 
     * @param sample1 Primeira amostra (baseline)
     * @param sample2 Segunda amostra (candidato)
     * @param alpha Nível de significância (padrão 0.05)
     * @return StatisticalTestResult com análise completa
     */
    public static StatisticalTestResult welchTTestFull(double[] sample1, double[] sample2, double alpha) {
        int n1 = sample1.length;
        int n2 = sample2.length;
        
        if (n1 < 2 || n2 < 2) {
            throw new IllegalArgumentException("Cada amostra deve ter pelo menos 2 medições");
        }
        
        double mean1 = Arrays.stream(sample1).average().orElse(0.0);
        double mean2 = Arrays.stream(sample2).average().orElse(0.0);
        double var1 = Arrays.stream(sample1).map(x -> Math.pow(x - mean1, 2)).sum() / (n1 - 1);
        double var2 = Arrays.stream(sample2).map(x -> Math.pow(x - mean2, 2)).sum() / (n2 - 1);
        
        // Teste t de Welch
        double standardError = Math.sqrt(var1 / n1 + var2 / n2);
        double tStatistic = (mean1 - mean2) / standardError;
        
        // Graus de liberdade de Welch-Satterthwaite
        double dfNum = Math.pow(var1 / n1 + var2 / n2, 2);
        double dfDen = Math.pow(var1 / n1, 2) / (n1 - 1) + Math.pow(var2 / n2, 2) / (n2 - 1);
        double df = dfNum / dfDen;
        
        // P-value bilateral
        double pValue = 2.0 * (1.0 - tDistributionCDF(Math.abs(tStatistic), df));
        
        // Cohen's d
        double effectSize = cohensD(mean1, mean2, var1, var2, n1, n2);
        EffectSizeInterpretation effectCategory = EffectSizeInterpretation.fromCohensD(effectSize);
        
        // Resultado
        boolean isSignificant = pValue < alpha;
        String interpretation = interpretResults(pValue, effectSize, isSignificant);
        
        return new StatisticalTestResult(
            pValue, tStatistic, df, isSignificant,
            effectSize, effectCategory, StatisticalTestMethod.WELCH_T_TEST,
            interpretation
        );
    }
    
    /**
     * Compara dois benchmarks e retorna análise completa.
     * 
     * @param baseline Medições do baseline
     * @param candidate Medições do candidato
     * @param baselineName Nome do baseline (opcional)
     * @param candidateName Nome do candidato (opcional)
     * @return BenchmarkComparisonResult com análise completa
     */
    public static BenchmarkComparisonResult compareBenchmarks(
            double[] baseline, double[] candidate,
            String baselineName, String candidateName) {
        
        StatisticalResult baselineStats = StatisticalAnalysis.analyzeMeasurements(baseline);
        StatisticalResult candidateStats = StatisticalAnalysis.analyzeMeasurements(candidate);
        StatisticalTestResult test = welchTTestFull(baseline, candidate, 0.05);
        
        double baselineMean = baselineStats.getMean();
        double candidateMean = candidateStats.getMean();
        double percentChange = ((candidateMean - baselineMean) / baselineMean) * 100.0;
        
        String summary = buildComparisonSummary(
            baselineName != null ? baselineName : "Baseline",
            candidateName != null ? candidateName : "Candidate",
            percentChange, test
        );
        
        return new BenchmarkComparisonResult(
            baselineStats, candidateStats, test, percentChange, summary
        );
    }
    
    /**
     * Compara dois benchmarks (sem nomes).
     */
    public static BenchmarkComparisonResult compareBenchmarks(double[] baseline, double[] candidate) {
        return compareBenchmarks(baseline, candidate, null, null);
    }
    
    private static String buildComparisonSummary(
            String baselineName, String candidateName,
            double percentChange, StatisticalTestResult test) {
        
        StringBuilder sb = new StringBuilder();
        String direction = percentChange < 0 ? "mais rápido" : "mais lento";
        
        if (test.isSignificant()) {
            sb.append(String.format("%s é %.1f%% %s que %s.",
                candidateName, Math.abs(percentChange), direction, baselineName));
            sb.append(" Diferença é ESTATISTICAMENTE SIGNIFICATIVA.");
        } else {
            sb.append(String.format("Não há diferença significativa entre %s e %s.",
                baselineName, candidateName));
            sb.append(" Variação observada pode ser ruído.");
        }
        
        return sb.toString();
    }
    
    /**
     * CDF da distribuição t (aproximação).
     */
    private static double tDistributionCDF(double t, double df) {
        // Aproximação usando transformação para normal para df grande
        if (df > 30) {
            return normalCDF(t);
        }
        
        // Aproximação simplificada para df pequeno
        double x = df / (df + t * t);
        return 1.0 - 0.5 * incompleteBeta(df / 2.0, 0.5, x);
    }
    
    /**
     * Função Beta incompleta regularizada (aproximação).
     */
    private static double incompleteBeta(double a, double b, double x) {
        // Approximação simples para casos comuns
        if (x <= 0) return 0.0;
        if (x >= 1) return 1.0;
        
        // Para uso em t-distribution, usar aproximação
        double bt = Math.exp(
            lgamma(a + b) - lgamma(a) - lgamma(b) +
            a * Math.log(x) + b * Math.log(1.0 - x)
        );
        
        if (x < (a + 1.0) / (a + b + 2.0)) {
            return bt * betaContinuedFraction(a, b, x) / a;
        } else {
            return 1.0 - bt * betaContinuedFraction(b, a, 1.0 - x) / b;
        }
    }
    
    private static double betaContinuedFraction(double a, double b, double x) {
        // Lentz's algorithm simplificado
        double qab = a + b;
        double qap = a + 1.0;
        double qam = a - 1.0;
        double c = 1.0;
        double d = 1.0 - qab * x / qap;
        if (Math.abs(d) < 1e-30) d = 1e-30;
        d = 1.0 / d;
        double h = d;
        
        for (int m = 1; m <= 100; m++) {
            int m2 = 2 * m;
            double aa = m * (b - m) * x / ((qam + m2) * (a + m2));
            d = 1.0 + aa * d;
            if (Math.abs(d) < 1e-30) d = 1e-30;
            c = 1.0 + aa / c;
            if (Math.abs(c) < 1e-30) c = 1e-30;
            d = 1.0 / d;
            h *= d * c;
            aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2));
            d = 1.0 + aa * d;
            if (Math.abs(d) < 1e-30) d = 1e-30;
            c = 1.0 + aa / c;
            if (Math.abs(c) < 1e-30) c = 1e-30;
            d = 1.0 / d;
            double del = d * c;
            h *= del;
            if (Math.abs(del - 1.0) < 1e-8) break;
        }
        return h;
    }
    
    private static double lgamma(double x) {
        // Stirling's approximation
        double[] cof = {
            76.18009172947146, -86.50532032941677,
            24.01409824083091, -1.231739572450155,
            0.1208650973866179e-2, -0.5395239384953e-5
        };
        double y = x;
        double tmp = x + 5.5;
        tmp -= (x + 0.5) * Math.log(tmp);
        double ser = 1.000000000190015;
        for (int j = 0; j <= 5; j++) {
            ser += cof[j] / ++y;
        }
        return -tmp + Math.log(2.5066282746310005 * ser / x);
    }
    
    /**
     * Tamanho do efeito (Cohen's d).
     * 
     * Magnitude da diferença entre duas médias.
     * 
     * Interpretação:
     * |d| &lt; 0.2:   Efeito insignificante
     * 0.2 ≤ |d| &lt; 0.5:  Efeito pequeno
     * 0.5 ≤ |d| &lt; 0.8:  Efeito médio
     * |d| ≥ 0.8:   Efeito grande
     */
    public static double cohensD(double mean1, double mean2, double var1, double var2,
                                 int n1, int n2) {
        // Pooled standard deviation
        double pooledVar = ((n1 - 1) * var1 + (n2 - 1) * var2) / (n1 + n2 - 2);
        double pooledStdDev = Math.sqrt(pooledVar);
        
        if (pooledStdDev == 0) return 0;
        
        // d = (mean1 - mean2) / pooled_std
        return (mean1 - mean2) / pooledStdDev;
    }
    
    /**
     * GAP-006 FIX: Aligned p-value lookup table with Node.js and C# (7-bucket, more granular for small df).
     * Calcula p-value para teste t (two-tailed).
     */
    private static double calculateTTestPValue(double tValue, int df) {
        if (df >= 30) {
            return 2 * (1 - normalCDF(Math.abs(tValue)));
        }
        
        // 7-bucket lookup table aligned with Node.js AdvancedStatistics.js and C# AdvancedStatistics.cs
        double absT = Math.abs(tValue);
        if (absT > 4.0) return 0.001;
        if (absT > 3.0) return 0.01;
        if (absT > 2.5) return 0.02;
        if (absT > 2.0) return 0.05;
        if (absT > 1.5) return 0.10;
        if (absT > 1.0) return 0.15;
        return 0.30;
    }
    
    /**
     * CDF da distribuição normal (aproximação de Abramowitz e Stegun).
     */
    private static double normalCDF(double x) {
        double b1 = 0.319381530;
        double b2 = -0.356563782;
        double b3 = 1.781477937;
        double b4 = -1.821255978;
        double b5 = 1.330274429;
        double p = 0.2316419;
        double c = 0.39894228;
        
        if (x >= 0.0) {
            double t = 1.0 / (1.0 + p * x);
            return 1.0 - c * Math.exp(-x * x / 2.0) * t
                    * (b1 + t * (b2 + t * (b3 + t * (b4 + t * b5))));
        } else {
            double t = 1.0 / (1.0 - p * x);
            return c * Math.exp(-x * x / 2.0) * t
                    * (b1 + t * (b2 + t * (b3 + t * (b4 + t * b5))));
        }
    }
    
    /**
     * Interpreta resultados do teste estatístico em linguagem natural.
     */
    private static String interpretResults(double pValue, double effectSize, 
                                          boolean isSignificant) {
        StringBuilder sb = new StringBuilder();
        
        if (isSignificant && pValue < 0.01) {
            sb.append("MUITO SIGNIFICATIVO (p < 0.01): Diferença observada tem <1% chance de ser ruído. ");
        } else if (isSignificant) {
            sb.append("SIGNIFICATIVO (p < 0.05): Diferença observada tem <5% chance de ser ruído. ");
        } else {
            sb.append("NÃO SIGNIFICATIVO (p ≥ 0.05): Diferença pode ser ruído. ");
        }
        
        // Tamanho do efeito
        double d = Math.abs(effectSize);
        if (d < 0.2) {
            sb.append("Efeito INSIGNIFICANTE (|d| < 0.2).");
        } else if (d < 0.5) {
            sb.append("Efeito PEQUENO (|d| < 0.5).");
        } else if (d < 0.8) {
            sb.append("Efeito MÉDIO (|d| < 0.8).");
        } else {
            sb.append("Efeito GRANDE (|d| ≥ 0.8).");
        }
        
        return sb.toString();
    }
    
    /**
     * Poder estatístico (probabilidade de detectar efeito real se existir).
     */
    public static double statisticalPower(double effectSize, int sampleSize,
                                         double significanceLevel) {
        double noncentrality = effectSize * Math.sqrt(sampleSize / 2.0);
        
        if (noncentrality < 1.0) return 0.2;
        if (noncentrality < 2.0) return 0.4;
        if (noncentrality < 3.0) return 0.7;
        if (noncentrality < 4.0) return 0.85;
        return 0.95;
    }
    
    // Helper methods
    
    private static double calculateMean(List<Long> values) {
        if (values.isEmpty()) return 0.0;
        return values.stream().mapToLong(Long::longValue).average().orElse(0.0);
    }
    
    private static double calculateVariance(List<Long> values) {
        if (values.isEmpty() || values.size() < 2) return 0.0;
        double mean = calculateMean(values);
        double sum = 0.0;
        for (Long value : values) {
            sum += Math.pow(value - mean, 2);
        }
        return sum / (values.size() - 1); // Sample variance
    }
}
