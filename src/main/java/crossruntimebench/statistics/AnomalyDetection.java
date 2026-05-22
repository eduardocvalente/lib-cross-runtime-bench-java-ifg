package crossruntimebench.statistics;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Detecção de anomalias em dados de benchmark.
 * 
 * FUNCIONALIDADES:
 * 1. Detecção de Drift Temporal - tendência crescente/decrescente ao longo do tempo
 * 2. Análise de Segmentos - compara início vs fim da execução
 * 3. Detecção de Bimodalidade - identifica distribuições com múltiplos picos
 * 4. Validação de GC - detecta padrões anormais de coleta
 * 5. Análise de CPU - detecta throttling e anomalias
 */
public class AnomalyDetection {
    
    // ==================== Drift Temporal ====================
    
    /**
     * Detecta drift temporal (tendência) nos dados de medição.
     * 
     * MÉTODOS:
     * - Regressão linear: calcula slope (inclinação da reta)
     * - Mann-Kendall: teste não-paramétrico de tendência
     * - Segmentação: compara quartis inicial vs final
     */
    public static DriftAnalysisResult analyzeDrift(long[] measurements) {
        if (measurements.length < 10)
            return new DriftAnalysisResult(false, 0, 0, "None", "Amostras insuficientes", 
                0, 1, 0, null);
        
        double[] data = java.util.Arrays.stream(measurements).asDoubleStream().toArray();
        
        // 1. Regressão Linear Simples
        LinearRegressionResult regression = calculateLinearRegression(data);
        
        // 2. Teste de tendência Mann-Kendall
        MannKendallResult mkResult = mannKendallTest(data);
        
        // 3. Análise de segmentos
        SegmentAnalysis segments = analyzeSegments(data);
        
        // Calcular CV% (coefficient of variation)
        double meanValue = Arrays.stream(data).average().orElse(0);
        double variance = Arrays.stream(data).map(x -> (x - meanValue) * (x - meanValue)).sum() / data.length;
        double stdDev = Math.sqrt(variance);
        double cvPercent = meanValue > 0 ? (stdDev / meanValue) * 100 : 0;
        
        // Determinar tipo de drift
        String driftType = determineDriftType(regression.slope, mkResult.tau, mkResult.pValue, 
                                              segments, cvPercent);
        
        // Calcular magnitude do drift
        double driftMagnitude = calculateDriftMagnitude(data, regression);
        
        // Gerar interpretação
        String interpretation = generateDriftInterpretation(driftType, driftMagnitude, regression, 
                                                            mkResult.tau, mkResult.pValue, segments);
        
        return new DriftAnalysisResult(
            !driftType.equals("None"),
            regression.slope,
            driftMagnitude,
            driftType,
            interpretation,
            mkResult.tau,
            mkResult.pValue,
            regression.rSquared,
            segments
        );
    }
    
    /**
     * Regressão linear simples: y = a + bx
     */
    private static LinearRegressionResult calculateLinearRegression(double[] data) {
        int n = data.length;
        double sumX = 0, sumY = 0, sumXY = 0, sumX2 = 0, sumY2 = 0;
        
        for (int i = 0; i < n; i++) {
            sumX += i;
            sumY += data[i];
            sumXY += i * data[i];
            sumX2 += i * i;
            sumY2 += data[i] * data[i];
        }
        
        double meanX = sumX / n;
        double meanY = sumY / n;
        
        // Slope (b) = Σ(xi - x̄)(yi - ȳ) / Σ(xi - x̄)²
        double numerator = sumXY - n * meanX * meanY;
        double denominator = sumX2 - n * meanX * meanX;
        
        double slope = denominator != 0 ? numerator / denominator : 0;
        double intercept = meanY - slope * meanX;
        
        // R² = 1 - (SS_residual / SS_total)
        double ssTotal = sumY2 - n * meanY * meanY;
        double ssResidual = 0;
        for (int i = 0; i < n; i++) {
            double predicted = intercept + slope * i;
            ssResidual += (data[i] - predicted) * (data[i] - predicted);
        }
        
        double rSquared = ssTotal != 0 ? 1 - (ssResidual / ssTotal) : 0;
        
        return new LinearRegressionResult(slope, intercept, rSquared);
    }
    
    /**
     * Teste Mann-Kendall para detecção de tendência não-paramétrica.
     */
    private static MannKendallResult mannKendallTest(double[] data) {
        int n = data.length;
        int s = 0;
        
        // Calcular S: soma de sgn(xj - xi) para todos i < j
        for (int i = 0; i < n - 1; i++) {
            for (int j = i + 1; j < n; j++) {
                s += (int) Math.signum(data[j] - data[i]);
            }
        }
        
        // Tau de Kendall: S / [n(n-1)/2]
        double tau = (2.0 * s) / (n * (n - 1));
        
        // Variância de S (sem ties)
        double varS = (n * (n - 1) * (2 * n + 5)) / 18.0;
        
        // Z-score
        double z = s > 0 ? (s - 1) / Math.sqrt(varS) :
                   s < 0 ? (s + 1) / Math.sqrt(varS) : 0;
        
        // P-value (two-tailed) usando aproximação normal
        double pValue = 2 * (1 - normalCDF(Math.abs(z)));
        
        return new MannKendallResult(tau, pValue);
    }
    
    /**
     * Analisa segmentos do benchmark (início, meio, fim).
     */
    private static SegmentAnalysis analyzeSegments(double[] data) {
        int n = data.length;
        int segmentSize = n / 4;
        
        if (segmentSize < 5)
            return new SegmentAnalysis(0, 0, 0, 0, 0, 0, 0);
        
        // Dividir em quartis
        double[] firstQuarter = Arrays.copyOfRange(data, 0, segmentSize);
        double[] lastQuarter = Arrays.copyOfRange(data, n - segmentSize, n);
        double[] middleHalf = Arrays.copyOfRange(data, segmentSize, n - segmentSize);
        
        double firstMean = Arrays.stream(firstQuarter).average().orElse(0);
        double lastMean = Arrays.stream(lastQuarter).average().orElse(0);
        double middleMean = Arrays.stream(middleHalf).average().orElse(0);
        
        double firstStdDev = calculateStdDev(firstQuarter);
        double lastStdDev = calculateStdDev(lastQuarter);
        
        // Percentual de mudança do início para o fim
        double changePercent = ((lastMean - firstMean) / firstMean) * 100;
        
        return new SegmentAnalysis(
            firstMean, lastMean, middleMean,
            firstStdDev, lastStdDev,
            changePercent,
            lastStdDev / firstStdDev
        );
    }
    
    /**
     * Determina o tipo de drift baseado em testes estatísticos.
     */
    private static String determineDriftType(double slope, double tau, double pValue,
                                            SegmentAnalysis segments, double cvPercent) {
        final double SIGNIFICANCE_LEVEL = 0.05;
        
        // Threshold adaptativo baseado em CV%
        double adaptiveThreshold = 5.0;
        if (cvPercent > 10.0) {
            adaptiveThreshold = cvPercent * 3.0;
        } else if (cvPercent > 6.0) {
            adaptiveThreshold = cvPercent * 2.5;
        } else if (cvPercent > 3.0) {
            adaptiveThreshold = cvPercent * 2.0;
        }
        
        boolean isSignificant = pValue < SIGNIFICANCE_LEVEL;
        boolean hasSignificantChange = Math.abs(segments.changePercent) >= adaptiveThreshold;
        
        if (!isSignificant && !hasSignificantChange)
            return "None";
        
        // Verificar se é gradual ou abrupto
        boolean isGradual = segments.stdDevRatio < 2.0;
        
        if (tau > 0.1 || segments.changePercent > adaptiveThreshold) {
            return isGradual ? "GradualIncrease" : "SuddenIncrease";
        } else if (tau < -0.1 || segments.changePercent < -adaptiveThreshold) {
            return isGradual ? "GradualDecrease" : "SuddenDecrease";
        }
        
        return "Oscillating";
    }
    
    /**
     * Calcula a magnitude do drift em percentual.
     */
    private static double calculateDriftMagnitude(double[] data, LinearRegressionResult regression) {
        double firstPredicted = regression.intercept;
        double lastPredicted = regression.intercept + regression.slope * (data.length - 1);
        
        return ((lastPredicted - firstPredicted) / firstPredicted) * 100;
    }
    
    /**
     * Gera interpretação textual do drift.
     */
    private static String generateDriftInterpretation(String driftType, double magnitude,
                                                      LinearRegressionResult regression,
                                                      double tau, double pValue,
                                                      SegmentAnalysis segments) {
        if (driftType.equals("None"))
            return "✓ Sem drift temporal detectado. Medições estáveis ao longo do tempo.";
        
        StringBuilder sb = new StringBuilder();
        sb.append("⚠️  DRIFT TEMPORAL DETECTADO: ").append(driftType).append("\n\n");
        sb.append(String.format("Magnitude: %+.2f%%\n", magnitude));
        sb.append(String.format("Mann-Kendall τ: %.4f (p=%.4f)\n", tau, pValue));
        sb.append(String.format("R²: %.4f\n\n", regression.rSquared));
        
        sb.append("Segmentos:\n");
        sb.append(String.format("  Início (Q1): %.2fms ± %.3fms\n", 
                   segments.firstQuarterMean / 1_000_000, segments.firstQuarterStdDev / 1_000_000));
        sb.append(String.format("  Fim (Q4):    %.2fms ± %.3fms\n",
                   segments.lastQuarterMean / 1_000_000, segments.lastQuarterStdDev / 1_000_000));
        sb.append(String.format("  Mudança:     %+.2f%%\n\n", segments.changePercent));
        
        sb.append("Causas Prováveis:\n");
        if (driftType.contains("Increase")) {
            sb.append("  • Pressão de memória / GC\n");
            sb.append("  • Thermal throttling\n");
            sb.append("  • Contenção de recursos\n\n");
            sb.append("Recomendações:\n");
            sb.append("  • Dividir benchmark em execuções menores\n");
            sb.append("  • Analisar métricas de GC\n");
            sb.append("  • Considerar cooldown entre iterações\n");
        } else if (driftType.contains("Decrease")) {
            sb.append("  • JIT ainda otimizando (warmup insuficiente)\n");
            sb.append("  • Cache warming\n\n");
            sb.append("Recomendações:\n");
            sb.append("  • Aumentar período de warmup\n");
            sb.append("  • Usar WarmupManager com detecção de estabilidade\n");
        }
        
        return sb.toString();
    }
    
    // ==================== Análise de GC ====================
    
    /**
     * Analisa padrões de GC para detectar anomalias.
     */
    public static GcAnomalyResult analyzeGcPattern(int gen0, int gen1, int gen2) {
        List<String> anomalies = new ArrayList<>();
        
        if (gen0 == 0 && gen1 == 0 && gen2 == 0) {
            // FIX J-1: No anomaly means severity=NONE and empty array.
            // Previously returned severity="LOW" with a status string in anomalies,
            // making HasAnomalies=false inconsistent with Severity=LOW.
            return new GcAnomalyResult(false, "NONE",
                new String[0],
                "Nenhuma coleta detectada");
        }
        
        String severity = "NONE";
        
        // Anomalia: Gen0 ≈ Gen1 ≈ Gen2
        if (gen0 > 0 && gen1 > 0 && gen2 > 0) {
            double ratio01 = (double) gen0 / gen1;
            double ratio12 = (double) gen1 / gen2;
            
            if (ratio01 < 2.0 && ratio12 < 2.0) {
                anomalies.add("⚠️  Gen0 ≈ Gen1 ≈ Gen2: Indica coletas forçadas ou objetos sobrevivendo demais");
                severity = "HIGH";
            } else if (ratio01 < 5.0) {
                anomalies.add("⚠️  Gen0/Gen1 ratio baixo: Muitos objetos sobrevivendo Gen0");
                if (!severity.equals("HIGH")) severity = "MEDIUM";
            }
        }
        
        // Anomalia: Gen2 muito alto
        if (gen2 > 5) {
            anomalies.add(String.format("⚠️  Gen2 alto (%d): Alocação excessiva de objetos de longa vida", gen2));
            if (!severity.equals("HIGH")) severity = "MEDIUM";
        }
        
        // Anomalia: Muitas coletas totais
        int totalCollections = gen0 + gen1 + gen2;
        if (totalCollections > 50) {
            anomalies.add(String.format("⚠️  Total de coletas alto (%d): Considere otimizar alocações", totalCollections));
            if (severity.equals("NONE")) severity = "LOW";
        }
        
        // FIX J-1: Do not add status strings to anomalies when GC is normal.
        // Empty array = no anomalies; status text belongs only in interpretation/summary.
        String interpretation = generateGcInterpretation(gen0, gen1, gen2, anomalies);
        
        return new GcAnomalyResult(
            !severity.equals("NONE"),
            severity,
            anomalies.toArray(new String[0]),
            interpretation
        );
    }
    
    private static String generateGcInterpretation(int gen0, int gen1, int gen2, List<String> anomalies) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("GC Pattern: Gen0=%d, Gen1=%d, Gen2=%d\n", gen0, gen1, gen2));
        
        if (gen0 > 0 && gen1 > 0) {
            sb.append(String.format("  Gen0/Gen1 ratio: %.1fx (esperado: >5x)\n", (double) gen0 / gen1));
        }
        if (gen1 > 0 && gen2 > 0) {
            sb.append(String.format("  Gen1/Gen2 ratio: %.1fx (esperado: >5x)\n", (double) gen1 / gen2));
        }
        
        sb.append("\n");
        for (String anomaly : anomalies) {
            sb.append(anomaly).append("\n");
        }
        
        return sb.toString();
    }
    
    // ==================== Análise de CPU ====================
    
    /**
     * Analisa métricas de CPU para detectar anomalias.
     */
    public static CpuAnomalyResult analyzeCpuMetrics(
            double cpuPercent,
            double userTimeMs,
            double systemTimeMs,
            double elapsedMs,
            int processorCount) {
        
        List<String> anomalies = new ArrayList<>();
        String severity = "NONE";
        
        double totalCpuTime = userTimeMs + systemTimeMs;
        double userRatio = totalCpuTime > 0 ? userTimeMs / totalCpuTime : 1.0;
        double systemRatio = 1.0 - userRatio;
        
        // Anomalia: System time alto (>30%)
        if (systemRatio > 0.30 && systemTimeMs > 1000) {
            anomalies.add(String.format("⚠️  System time alto (%.1f%%): Muitas syscalls ou I/O", 
                                       systemRatio * 100));
            severity = "MEDIUM";
        }
        
        // Anomalia: CPU muito baixo (<50%)
        if (cpuPercent < 50 && elapsedMs > 1000) {
            anomalies.add(String.format("⚠️  CPU baixo (%.1f%%): Possível I/O bound ou throttling", cpuPercent));
            if (severity.equals("NONE")) severity = "LOW";
        }
        
        // Info: CPU > 100% (multi-thread)
        if (cpuPercent > 100) {
            int estimatedThreads = (int) Math.ceil(cpuPercent / 100.0);
            anomalies.add(String.format("ℹ️  CPU > 100%% (%.1f%%): Usando ~%d cores", cpuPercent, estimatedThreads));
        }
        
        // Anomalia: Eficiência CPU baixa
        if (elapsedMs > 0 && totalCpuTime > 0) {
            double cpuEfficiency = (totalCpuTime / elapsedMs) * 100;
            if (cpuEfficiency < 50) {
                anomalies.add(String.format("⚠️  Eficiência CPU baixa (%.1f%%): Possível contenção ou I/O wait",
                                           cpuEfficiency));
                if (severity.equals("NONE")) severity = "LOW";
            }
        }
        
        if (anomalies.isEmpty()) {
            anomalies.add("✓ Métricas de CPU normais");
        }
        
        return new CpuAnomalyResult(
            !severity.equals("NONE"),
            severity,
            cpuPercent,
            (cpuPercent / (processorCount * 100.0)) * 100.0,
            userRatio,
            systemRatio,
            anomalies.toArray(new String[0])
        );
    }
    
    // ==================== Análise Completa ====================
    
    /**
     * Executa análise completa de anomalias no resultado do benchmark.
     */
    public static FullAnomalyReport analyzeBenchmarkResult(
            long[] measurements,
            int gen0, int gen1, int gen2,
            double cpuPercent,
            double userTimeMs,
            double systemTimeMs,
            double elapsedMs,
            int processorCount) {
        
        DriftAnalysisResult driftAnalysis = analyzeDrift(measurements);
        GcAnomalyResult gcAnalysis = analyzeGcPattern(gen0, gen1, gen2);
        CpuAnomalyResult cpuAnalysis = analyzeCpuMetrics(cpuPercent, userTimeMs, systemTimeMs, 
                                                         elapsedMs, processorCount);
        
        // Calcular CV%
        double meanValue = Arrays.stream(measurements).average().orElse(0);
        double variance = Arrays.stream(measurements).mapToDouble(x -> (double)x)
                                .map(x -> (x - meanValue) * (x - meanValue))
                                .sum() / measurements.length;
        double stdDev = Math.sqrt(variance);
        double cvPercent = meanValue > 0 ? (stdDev / meanValue) * 100 : 0;
        
        // Determinar severidade geral
        // FIX J-1: Default "NONE" — driftSeverity só é elevado quando hasDrift=true.
        // Antes era "LOW" como default, o que forçava overallSeverity="LOW" mesmo sem
        // nenhuma anomalia real (drift=false, gc=NONE, cpu=NONE → ainda retornava LOW).
        String driftSeverity = "NONE";
        if (driftAnalysis.hasDrift) {
            driftSeverity = "LOW"; // mínimo LOW quando drift confirmado
            boolean hasRealGcAnomaly = gcAnalysis.hasAnomalies && 
                                       (gcAnalysis.severity.equals("MEDIUM") || gcAnalysis.severity.equals("HIGH"));
            boolean hasRealCpuAnomaly = cpuAnalysis.hasAnomalies &&
                                        (cpuAnalysis.severity.equals("MEDIUM") || cpuAnalysis.severity.equals("HIGH"));
            boolean hasCause = hasRealGcAnomaly || hasRealCpuAnomaly;
            
            if (!hasCause) {
                driftSeverity = "LOW";
            } else {
                double driftMagnitude = Math.abs(driftAnalysis.driftMagnitudePercent);
                double driftToCvRatio = cvPercent > 0 ? driftMagnitude / cvPercent : 0;
                
                if (driftToCvRatio > 3.0) {
                    driftSeverity = "HIGH";
                } else if (driftToCvRatio > 2.0) {
                    driftSeverity = "MEDIUM";
                } else {
                    driftSeverity = "LOW";
                }
            }
        }
        
        // Determinar severidade geral combinada
        String overallSeverity = getMaxSeverity(driftSeverity, gcAnalysis.severity, cpuAnalysis.severity);
        
        // FIX J-1: hasDrift alone is sufficient to mark HasAnomalies=true.
        // Previously required gc/cpu co-occurrence, which left HasAnomalies=false
        // while Severity=LOW when drift was the only finding — an inconsistency.
        boolean hasAnyAnomaly = driftAnalysis.hasDrift ||
                               (gcAnalysis.hasAnomalies && !gcAnalysis.severity.equals("NONE")) ||
                               (cpuAnalysis.hasAnomalies && !cpuAnalysis.severity.equals("NONE"));
        
        String summary = generateFullSummary(driftAnalysis, gcAnalysis, cpuAnalysis, overallSeverity);
        
        return new FullAnomalyReport(
            hasAnyAnomaly,
            overallSeverity,
            driftAnalysis,
            gcAnalysis,
            cpuAnalysis,
            summary
        );
    }
    
    private static String getMaxSeverity(String... severities) {
        int maxLevel = 0;
        String result = "NONE";
        
        for (String s : severities) {
            int level = getSeverityLevel(s);
            if (level > maxLevel) {
                maxLevel = level;
                result = s;
            }
        }
        
        return result;
    }
    
    private static int getSeverityLevel(String severity) {
        switch (severity) {
            case "CRITICAL": return 4;
            case "HIGH": return 3;
            case "MEDIUM": return 2;
            case "LOW": return 1;
            default: return 0;
        }
    }
    
    private static String generateFullSummary(DriftAnalysisResult drift, GcAnomalyResult gc,
                                             CpuAnomalyResult cpu, String severity) {
        StringBuilder sb = new StringBuilder();
        sb.append("RELATORIO DE ANOMALIAS\n");
        sb.append("=====================\n\n");
        
        sb.append("Severidade Geral: ").append(severity).append("\n\n");
        
        sb.append("DRIFT TEMPORAL\n");
        sb.append("--------------\n");
        sb.append("Status: ").append(drift.hasDrift ? drift.driftType : "Estavel").append("\n");
        if (drift.hasDrift) {
            sb.append(String.format("Magnitude: %+.2f%%\n", drift.driftMagnitudePercent));
        }
        sb.append("\n");
        
        sb.append("GARBAGE COLLECTOR\n");
        sb.append("-----------------\n");
        sb.append("Status: ").append(gc.hasAnomalies ? "Anomalias detectadas" : "Normal").append("\n");
        if (gc.anomalies.length > 0) {
            sb.append("  ").append(gc.anomalies[0]).append("\n");
        }
        sb.append("\n");
        
        sb.append("CPU\n");
        sb.append("---\n");
        sb.append("Status: ").append(cpu.hasAnomalies ? "Anomalias detectadas" : "Normal").append("\n");
        sb.append(String.format("CPU: %.1f%% (User: %.0f%%, System: %.0f%%)\n\n",
                   cpu.cpuPercent, cpu.userRatio * 100, cpu.systemRatio * 100));
        
        if (getSeverityLevel(severity) >= getSeverityLevel("MEDIUM")) {
            sb.append("RECOMENDACOES\n");
            sb.append("-------------\n");
            if (drift.hasDrift) sb.append("- Dividir benchmark em execucoes menores\n");
            if (gc.hasAnomalies) sb.append("- Revisar padroes de alocacao de memoria\n");
            if (cpu.hasAnomalies) sb.append("- Verificar carga do sistema\n");
        }
        
        return sb.toString();
    }
    
    // ==================== Utilidades ====================
    
    private static double calculateStdDev(double[] data) {
        if (data.length == 0) return 0;
        double mean = Arrays.stream(data).average().orElse(0);
        double sumSquaredDiff = Arrays.stream(data).map(x -> (x - mean) * (x - mean)).sum();
        return Math.sqrt(sumSquaredDiff / data.length);
    }
    
    private static double normalCDF(double z) {
        // Aproximação rápida da CDF normal padrão (Abramowitz and Stegun)
        return 0.5 * (1 + Math.signum(z) * Math.sqrt(1 - Math.exp(-2 * z * z / Math.PI)));
    }
    
    // ==================== Result Classes ====================
    
    public static class DriftAnalysisResult {
        public boolean hasDrift;
        public double slopePerSample;
        public double driftMagnitudePercent;
        public String driftType;
        public String interpretation;
        public double mannKendallTau;
        public double mannKendallPValue;
        public double rSquared;
        public SegmentAnalysis segmentAnalysis;
        
        public DriftAnalysisResult(boolean hasDrift, double slopePerSample, double driftMagnitudePercent,
                                  String driftType, String interpretation, double tau, double pValue,
                                  double rSquared, SegmentAnalysis segments) {
            this.hasDrift = hasDrift;
            this.slopePerSample = slopePerSample;
            this.driftMagnitudePercent = driftMagnitudePercent;
            this.driftType = driftType;
            this.interpretation = interpretation;
            this.mannKendallTau = tau;
            this.mannKendallPValue = pValue;
            this.rSquared = rSquared;
            this.segmentAnalysis = segments;
        }
    }
    
    public static class SegmentAnalysis {
        public double firstQuarterMean;
        public double lastQuarterMean;
        public double middleMean;
        public double firstQuarterStdDev;
        public double lastQuarterStdDev;
        public double changePercent;
        public double stdDevRatio;
        
        public SegmentAnalysis(double firstMean, double lastMean, double middleMean,
                              double firstStdDev, double lastStdDev, double changePercent, double stdDevRatio) {
            this.firstQuarterMean = firstMean;
            this.lastQuarterMean = lastMean;
            this.middleMean = middleMean;
            this.firstQuarterStdDev = firstStdDev;
            this.lastQuarterStdDev = lastStdDev;
            this.changePercent = changePercent;
            this.stdDevRatio = stdDevRatio;
        }
    }
    
    public static class LinearRegressionResult {
        public double slope;
        public double intercept;
        public double rSquared;
        
        public LinearRegressionResult(double slope, double intercept, double rSquared) {
            this.slope = slope;
            this.intercept = intercept;
            this.rSquared = rSquared;
        }
    }
    
    public static class MannKendallResult {
        public double tau;
        public double pValue;
        
        public MannKendallResult(double tau, double pValue) {
            this.tau = tau;
            this.pValue = pValue;
        }
    }
    
    public static class GcAnomalyResult {
        public boolean hasAnomalies;
        public String severity;
        public String[] anomalies;
        public String interpretation;
        
        public GcAnomalyResult(boolean hasAnomalies, String severity, String[] anomalies, String interpretation) {
            this.hasAnomalies = hasAnomalies;
            this.severity = severity;
            this.anomalies = anomalies;
            this.interpretation = interpretation;
        }
    }
    
    public static class CpuAnomalyResult {
        public boolean hasAnomalies;
        public String severity;
        public double cpuPercent;
        public double normalizedCpuPercent;
        public double userRatio;
        public double systemRatio;
        public String[] anomalies;
        
        public CpuAnomalyResult(boolean hasAnomalies, String severity, double cpuPercent,
                               double normalizedCpuPercent, double userRatio, double systemRatio,
                               String[] anomalies) {
            this.hasAnomalies = hasAnomalies;
            this.severity = severity;
            this.cpuPercent = cpuPercent;
            this.normalizedCpuPercent = normalizedCpuPercent;
            this.userRatio = userRatio;
            this.systemRatio = systemRatio;
            this.anomalies = anomalies;
        }
    }
    
    public static class FullAnomalyReport {
        public boolean hasAnomalies;
        public String overallSeverity;
        public DriftAnalysisResult driftAnalysis;
        public GcAnomalyResult gcAnalysis;
        public CpuAnomalyResult cpuAnalysis;
        public String summary;
        
        public FullAnomalyReport(boolean hasAnomalies, String overallSeverity,
                                DriftAnalysisResult drift, GcAnomalyResult gc,
                                CpuAnomalyResult cpu, String summary) {
            this.hasAnomalies = hasAnomalies;
            this.overallSeverity = overallSeverity;
            this.driftAnalysis = drift;
            this.gcAnalysis = gc;
            this.cpuAnalysis = cpu;
            this.summary = summary;
        }
    }
}
