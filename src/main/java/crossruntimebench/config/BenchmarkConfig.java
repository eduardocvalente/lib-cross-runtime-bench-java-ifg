package crossruntimebench.config;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Configuração completa para benchmarking com padrões pré-definidos.
 * 
 * Oferece 3 presets que cobrem 90% dos casos:
 * - DEFAULT: Balanceado (10-30s) - use na maioria dos casos
 * - FAST: Rápido (1-5s) - use durante desenvolvimento iterativo
 * - HIGH_PRECISION: Rigoroso (2-5min) - use para decisões críticas
 * 
 * Permite parametrização completa via Builder para casos específicos.
 */
public class BenchmarkConfig {
    
    // ==================== Enums ====================
    
    /**
     * Método de filtragem de outliers
     */
    public enum OutlierFilter {
        IQR("Tukey's IQR: Remove valores fora de [Q1-1.5*IQR, Q3+1.5*IQR]"),
        MAD("Median Absolute Deviation: Remove valores fora de [median ± 3*MAD]"),
        ZSCORE("Z-Score: Remove valores com |Z| > 3"),
        GRUBBS("Teste de Grubbs: Mais agressivo, testes formais"),
        NONE("Nenhuma filtragem");
        
        private final String description;
        OutlierFilter(String description) {
            this.description = description;
        }
        
        public String getDescription() { return description; }
    }
    
    /**
     * Nível de verbosidade do logging
     */
    public enum LogLevel {
        QUIET, NORMAL, VERBOSE
    }
    
    /**
     * Modo de alocação de memória.
     * Standard: Usa alocador padrão do JVM.
     * Arena: Pré-aloca n MB e aloca dali (controla fragmentação).
     */
    public enum MemoryAllocationMode {
        STANDARD("Alocador padrão do sistema"),
        ARENA("Pré-alocação com arena de memória controlada");
        
        private final String description;
        MemoryAllocationMode(String description) {
            this.description = description;
        }
        
        public String getDescription() { return description; }
    }
    
    // ==================== Presets ====================
    
    /**
     * Configuração DEFAULT: Balanceada, OK para maioria dos casos
     * - Warmup: 100 iterações com CV% detection
     * - Medição: 50 iterações
     * - Outliers: IQR (Tukey)
     * - Forks: 3 (isolamento de estado entre execuções)
     * - Total: ~30-60 segundos
     */
    // FIX J-3: enableAnomalyDetection habilitado para que hasDrift/hasAnomalies sejam
    // preenchidos no output (antes era false por omissão).
    // FIX J-4: warmup e measurement aumentados de 100/50 para 1000/1000 — mínimo
    // necessário para estabilizar JIT (C2 compiler) e obter IC95% confiável.
    public static final BenchmarkConfig DEFAULT = new Builder()
        .withWarmupIterations(1000)
        .withMeasurementIterations(1000)
        .withOutlierFilter(OutlierFilter.IQR)
        .withAdaptiveWarmup(true)
        .withCpuAffinity(true)
        .withCpuAffinityCore(0)
        .withForks(3)
        .withEnableAnomalyDetection(true)
        .build();
    
    /**
     * Configuração FAST: Para dev iterativo (igual C#)
     * - Warmup: 10 iterações rápidas
     * - WarmupTimeSeconds: 1.0s
     * - Medição: 10 iterações
     * - Outliers: Nenhuma (muito rápido)
     * - Forks: 1 (sem overhead de forking para velocidade)
     * - Total: ~1-5 segundos
     */
    public static final BenchmarkConfig FAST = new Builder()
        .withWarmupIterations(10)
        .withWarmupTimeSeconds(1.0)
        .withMeasurementIterations(10)
        .withOutlierFilter(OutlierFilter.NONE)
        .withAdaptiveWarmup(false)
        .withCpuAffinity(false)
        .withForks(1)
        .build();
    
    /**
     * Configuração HIGH_PRECISION: Para análises críticas (igual C#)
     * - Warmup: 200 iterações com CV% detection
     * - Medição: 100 iterações
     * - Outliers: MAD (mais robusto)
     * - CPU Affinity: Isolamento agressivo
     * - Forks: 5 (máximo isolamento de estado)
     * - EnableProcessIsolation: true
     * - TargetCoefficientOfVariation: 2.0%
     * - EnableHardwareCounters: true
     * - EnableStatisticalTests: true
     * - Total: ~2-5 minutos
     */
    // FIX V-4: warmupIterations/measurementIterations restaurados para 200/100 (paridade com C# e Node).
    // FIX V-3: withEnableAnomalyDetection(true) adicionado — o preset mais rigoroso
    // deve incluir análise completa de anomalias.
    public static final BenchmarkConfig HIGH_PRECISION = new Builder()
        .withWarmupIterations(200)
        .withWarmupTimeSeconds(10.0)
        .withMeasurementIterations(100)
        .withCvTargetPercent(2.0)
        .withMinMeasurementTimeMs(500)
        // AUDIT-FIX A-1: Alinhado com C# HighPrecision (ambos usam IQR).
        // Era MAD antes — divergência causaria filtros diferentes entre runtimes no mesmo preset.
        .withOutlierFilter(OutlierFilter.IQR)
        .withAdaptiveWarmup(true)
        .withCpuAffinity(true)
        .withCpuAffinityCores(0, 1, 2, 3)
        .withForks(5)
        .withEnableProcessIsolation(true)
        .withCollectHardwareCounters(true)
        .withEnableStatisticalTests(true)
        .withEnableAnomalyDetection(true)
        .build();
    
    // ==================== Campos ====================
    
    private final int warmupIterations;
    private final int measurementIterations;
    private final long warmupTimeoutMs;  // Timeout máximo para warmup (em ms)
    private final double warmupTimeSeconds;  // Tempo máximo de warmup em segundos
    private final int minMeasurementTimeMs;  // Tempo mínimo total de medição
    private final OutlierFilter outlierFilter;
    private final boolean adaptiveWarmup;
    private final double cvTargetPercent;
    private final int cvStabilityWindow;
    private final boolean cpuAffinity;
    private final int[] cpuAffinityCores;
    private final boolean forceGc;
    private final int gcWaitTimeMs;
    private final int forks;
    private final boolean enableProcessIsolation;  // Ativa isolamento de processo
    private final int processTimeoutSeconds;  // Timeout para processo filho
    private final boolean collectHardwareCounters;
    private final boolean collectMemoryMetrics;
    private final boolean collectSystemMetrics;  // Coleta métricas de sistema
    private final boolean enableMultithreading;  // Habilita execução multithreaded
    private final int threadCount;  // Número de threads para benchmarks paralelos
    private final boolean enableStatisticalTests;  // Testes de significância estatística
    private final boolean enableAnomalyDetection;  // Análise de anomalias (drift, GC, CPU)
    private final double confidenceLevel;  // Nível de confiança (0.95 = 95%)
    private final Map<String, Object> baselineResults;  // Baseline para comparação
    private final MemoryAllocationMode memoryMode;  // Modo de alocação de memória
    private final int arenaSize;  // Tamanho da arena em MB
    private final int memoryAlignment;  // Alinhamento de memória (cache line)
    private final boolean detectCoordinatedOmission;  // Detecta latência omitida
    private final long expectedIntervalMs;  // Intervalo esperado entre operações
    private final boolean filterOutliers;  // Remove outliers extremos
    private final LogLevel logLevel;
    
    // ==================== Constructor (privado, via Builder) ====================
    
    private BenchmarkConfig(Builder builder) {
        this.warmupIterations = builder.warmupIterations;
        this.measurementIterations = builder.measurementIterations;
        this.warmupTimeoutMs = builder.warmupTimeoutMs;
        this.warmupTimeSeconds = builder.warmupTimeSeconds;
        this.minMeasurementTimeMs = builder.minMeasurementTimeMs;
        this.outlierFilter = builder.outlierFilter;
        this.adaptiveWarmup = builder.adaptiveWarmup;
        this.cvTargetPercent = builder.cvTargetPercent;
        this.cvStabilityWindow = builder.cvStabilityWindow;
        this.cpuAffinity = builder.cpuAffinity;
        this.cpuAffinityCores = builder.cpuAffinityCores;
        this.forceGc = builder.forceGc;
        this.gcWaitTimeMs = builder.gcWaitTimeMs;
        this.forks = builder.forks;
        this.enableProcessIsolation = builder.enableProcessIsolation;
        this.processTimeoutSeconds = builder.processTimeoutSeconds;
        this.collectHardwareCounters = builder.collectHardwareCounters;
        this.collectMemoryMetrics = builder.collectMemoryMetrics;
        this.collectSystemMetrics = builder.collectSystemMetrics;
        this.enableMultithreading = builder.enableMultithreading;
        this.threadCount = builder.threadCount;
        this.enableStatisticalTests = builder.enableStatisticalTests;
        this.enableAnomalyDetection = builder.enableAnomalyDetection;
        this.confidenceLevel = builder.confidenceLevel;
        this.baselineResults = builder.baselineResults;
        this.memoryMode = builder.memoryMode;
        this.arenaSize = builder.arenaSize;
        this.memoryAlignment = builder.memoryAlignment;
        this.detectCoordinatedOmission = builder.detectCoordinatedOmission;
        this.expectedIntervalMs = builder.expectedIntervalMs;
        this.filterOutliers = builder.filterOutliers;
        this.logLevel = builder.logLevel;
    }
    
    // ==================== Getters ====================
    
    public int getWarmupIterations() { return warmupIterations; }
    public int getMeasurementIterations() { return measurementIterations; }
    public long getWarmupTimeoutMs() { return warmupTimeoutMs; }
    public double getWarmupTimeSeconds() { return warmupTimeSeconds; }
    public int getMinMeasurementTimeMs() { return minMeasurementTimeMs; }
    public OutlierFilter getOutlierFilter() { return outlierFilter; }
    public boolean isAdaptiveWarmup() { return adaptiveWarmup; }
    public double getCvTargetPercent() { return cvTargetPercent; }
    public double getTargetCoefficientOfVariation() { return cvTargetPercent; }
    public int getCvStabilityWindow() { return cvStabilityWindow; }
    public boolean isCpuAffinity() { return cpuAffinity; }
    public boolean isEnableCpuAffinity() { return cpuAffinity; }
    public int[] getCpuAffinity() { return cpuAffinityCores; }
    public int[] getCpuAffinityCores() { return cpuAffinityCores; }
    public boolean isForceGc() { return forceGc; }
    public int getGcWaitTimeMs() { return gcWaitTimeMs; }
    public int getForks() { return forks; }
    public boolean isEnableProcessIsolation() { return enableProcessIsolation; }
    public int getProcessTimeoutSeconds() { return processTimeoutSeconds; }
    public boolean isCollectCpuMetrics() { return true; }
    public boolean isCollectHardwareCounters() { return collectHardwareCounters; }
    public boolean isEnableHardwareCounters() { return collectHardwareCounters; }
    public boolean isCollectMemoryMetrics() { return collectMemoryMetrics; }
    public boolean isCollectSystemMetrics() { return collectSystemMetrics; }
    public boolean isEnableMultithreading() { return enableMultithreading; }
    public int getThreadCount() { return threadCount; }
    public boolean isEnableStatisticalTests() { return enableStatisticalTests; }
    public boolean isEnableAnomalyDetection() { return enableAnomalyDetection; }
    public double getConfidenceLevel() { return confidenceLevel; }
    public Map<String, Object> getBaselineResults() { return baselineResults; }
    public MemoryAllocationMode getMemoryMode() { return memoryMode; }
    public int getArenaSize() { return arenaSize; }
    public int getMemoryAlignment() { return memoryAlignment; }
    public boolean isDetectCoordinatedOmission() { return detectCoordinatedOmission; }
    public long getExpectedIntervalMs() { return expectedIntervalMs; }
    public boolean isFilterOutliers() { return filterOutliers; }
    public LogLevel getLogLevel() { return logLevel; }
    
    // ==================== Builder ====================
    
    /**
     * Builder para construir configurações customizadas.
     * 
     * Exemplo:
     * <code>
     * BenchmarkConfig config = new BenchmarkConfig.Builder()
     *     .withMeasurementIterations(100)
     *     .withCpuAffinity(true)
     *     .build();
     * </code>
     */
    public static class Builder {
        private int warmupIterations = 100;
        private int measurementIterations = 50;
        private long warmupTimeoutMs = 3000;  // Timeout padrão: 3 segundos
        private double warmupTimeSeconds = 3.0;  // Tempo máximo de warmup
        private int minMeasurementTimeMs = 100;  // Tempo mínimo total de medição
        private OutlierFilter outlierFilter = OutlierFilter.IQR;
        private boolean adaptiveWarmup = true;
        private double cvTargetPercent = 5.0;
        private int cvStabilityWindow = 5;
        private boolean cpuAffinity = true;
        private int[] cpuAffinityCores = {0};
        private boolean forceGc = true;
        private int gcWaitTimeMs = 100;
        private int forks = 3;  // Padrão: 3 forks para isolamento de estado
        private boolean enableProcessIsolation = false;  // Isolamento de processo
        private int processTimeoutSeconds = 60;  // Timeout para processos filho
        private boolean collectHardwareCounters = true;
        private boolean collectMemoryMetrics = true;
        private boolean collectSystemMetrics = true;  // Coleta métricas de sistema
        private boolean enableMultithreading = false;  // Benchmarks multithreaded
        private int threadCount = Runtime.getRuntime().availableProcessors();
        private boolean enableStatisticalTests = false;  // Testes de significância
        private boolean enableAnomalyDetection = true;  // Análise de anomalias (drift, GC, CPU)
        private double confidenceLevel = 0.95;  // 95% confidence interval
        private Map<String, Object> baselineResults = null;  // Baseline comparativo
        private MemoryAllocationMode memoryMode = MemoryAllocationMode.STANDARD;
        private int arenaSize = 64;  // Tamanho da arena em MB
        private int memoryAlignment = 64;  // Cache line size típico
        private boolean detectCoordinatedOmission = false;  // Coordinated omission
        private long expectedIntervalMs = 1;  // Intervalo esperado em ms
        private boolean filterOutliers = true;  // Remove outliers extremos
        private LogLevel logLevel = LogLevel.NORMAL;
        
        public Builder withWarmupIterations(int warmupIterations) {
            this.warmupIterations = warmupIterations;
            return this;
        }
        
        public Builder withMeasurementIterations(int measurementIterations) {
            this.measurementIterations = measurementIterations;
            return this;
        }
        
        public Builder withWarmupTimeoutMs(long warmupTimeoutMs) {
            this.warmupTimeoutMs = warmupTimeoutMs;
            return this;
        }
        
        public Builder withOutlierFilter(OutlierFilter outlierFilter) {
            this.outlierFilter = outlierFilter;
            return this;
        }
        
        public Builder withAdaptiveWarmup(boolean adaptiveWarmup) {
            this.adaptiveWarmup = adaptiveWarmup;
            return this;
        }
        
        public Builder withCvTargetPercent(double cvTargetPercent) {
            this.cvTargetPercent = cvTargetPercent;
            return this;
        }
        
        public Builder withCvStabilityWindow(int cvStabilityWindow) {
            this.cvStabilityWindow = cvStabilityWindow;
            return this;
        }
        
        public Builder withCpuAffinity(boolean cpuAffinity) {
            this.cpuAffinity = cpuAffinity;
            return this;
        }
        
        public Builder withCpuAffinityCore(int core) {
            this.cpuAffinityCores = new int[]{core};
            return this;
        }
        
        public Builder withCpuAffinityCores(int... cores) {
            this.cpuAffinityCores = cores;
            return this;
        }
        
        public Builder withForceGc(boolean forceGc) {
            this.forceGc = forceGc;
            return this;
        }
        
        public Builder withGcWaitTimeMs(int gcWaitTimeMs) {
            this.gcWaitTimeMs = gcWaitTimeMs;
            return this;
        }
        
        public Builder withForks(int forks) {
            this.forks = forks;
            return this;
        }
        
        public Builder withCollectHardwareCounters(boolean collectHardwareCounters) {
            this.collectHardwareCounters = collectHardwareCounters;
            return this;
        }
        
        public Builder withCollectMemoryMetrics(boolean collectMemoryMetrics) {
            this.collectMemoryMetrics = collectMemoryMetrics;
            return this;
        }
        
        public Builder withLogLevel(LogLevel logLevel) {
            this.logLevel = logLevel;
            return this;
        }
        
        // ==================== Novos Métodos Builder (Equivalência C#) ====================
        
        public Builder withWarmupTimeSeconds(double warmupTimeSeconds) {
            this.warmupTimeSeconds = warmupTimeSeconds;
            this.warmupTimeoutMs = (long)(warmupTimeSeconds * 1000);
            return this;
        }
        
        public Builder withMinMeasurementTimeMs(int minMeasurementTimeMs) {
            this.minMeasurementTimeMs = minMeasurementTimeMs;
            return this;
        }
        
        public Builder withEnableProcessIsolation(boolean enableProcessIsolation) {
            this.enableProcessIsolation = enableProcessIsolation;
            return this;
        }
        
        public Builder withProcessTimeoutSeconds(int processTimeoutSeconds) {
            this.processTimeoutSeconds = processTimeoutSeconds;
            return this;
        }
        
        public Builder withCollectSystemMetrics(boolean collectSystemMetrics) {
            this.collectSystemMetrics = collectSystemMetrics;
            return this;
        }
        
        public Builder withEnableMultithreading(boolean enableMultithreading) {
            this.enableMultithreading = enableMultithreading;
            return this;
        }
        
        public Builder withThreadCount(int threadCount) {
            this.threadCount = threadCount;
            return this;
        }
        
        public Builder withEnableStatisticalTests(boolean enableStatisticalTests) {
            this.enableStatisticalTests = enableStatisticalTests;
            return this;
        }
        
        public Builder withEnableAnomalyDetection(boolean enableAnomalyDetection) {
            this.enableAnomalyDetection = enableAnomalyDetection;
            return this;
        }
        
        public Builder withConfidenceLevel(double confidenceLevel) {
            this.confidenceLevel = confidenceLevel;
            return this;
        }
        
        public Builder withBaselineResults(Map<String, Object> baselineResults) {
            this.baselineResults = baselineResults;
            return this;
        }
        
        public Builder withMemoryMode(MemoryAllocationMode memoryMode) {
            this.memoryMode = memoryMode;
            return this;
        }
        
        public Builder withArenaSize(int arenaSize) {
            this.arenaSize = arenaSize;
            return this;
        }
        
        public Builder withMemoryAlignment(int memoryAlignment) {
            this.memoryAlignment = memoryAlignment;
            return this;
        }
        
        public Builder withDetectCoordinatedOmission(boolean detectCoordinatedOmission) {
            this.detectCoordinatedOmission = detectCoordinatedOmission;
            return this;
        }
        
        public Builder withExpectedIntervalMs(long expectedIntervalMs) {
            this.expectedIntervalMs = expectedIntervalMs;
            return this;
        }
        
        public Builder withFilterOutliers(boolean filterOutliers) {
            this.filterOutliers = filterOutliers;
            return this;
        }
        
        public BenchmarkConfig build() {
            return new BenchmarkConfig(this);
        }
    }
}
