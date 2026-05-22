package crossruntimebench.models;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import java.io.FileWriter;
import java.io.IOException;
// AUDIT-FIX RC-2: Substituído LocalDateTime por Instant para garantir UTC — igual ao C# DateTime.UtcNow.
// LocalDateTime.now() usava hora local sem timezone, impossibilitando comparação cross-runtime.
import java.time.Instant;
import java.util.Map;

/**
 * Resultado completo de um benchmark com todas as métricas coletadas.
 * 
 * Contém:
 * - Timing: Média, mediana, desvio padrão, min, max
 * - Memory: Heap, non-heap, RSS (Resident Set Size)
 * - CPU: User time, system time, CPU %
 * - GC: Collections por generação (Gen0, Gen1, Gen2)
 * - Hardware Counters: Ciclos, instruções, IPC/CPI, cache
 * - Throughput: Operações por segundo
 * - Análise estatística: CV%, IC95%, sample count
 */
public class BenchmarkResult {
    
    private String name;
    private Instant timestamp;  // AUDIT-FIX RC-2: Instant = UTC explícito
    private int sampleCount;
    private TimingData timingData;
    private MemoryMetrics memoryMetrics;
    private CpuMetrics cpuMetrics;
    private GcMetrics gcMetrics;
    private HardwareCountersMetrics hardwareCounters;
    private ThroughputMetrics throughput;
    private double cvPercent;
    private double confidenceInterval95;
    private long confidenceIntervalLowerNs;
    private long confidenceIntervalUpperNs;
    private double marginOfErrorPercent;
    
    // ==================== Anomaly Analysis fields (v2.0) ====================
    private boolean hasAnomalies = false;
    private String anomalySeverity = "None";
    private boolean hasDrift = false;
    private String driftType = "None";
    private double driftMagnitudePercent = 0;
    private double mannKendallScore = 0;
    private double pearsonCorrelation = 0;
    private boolean mannKendallDetected = false;
    private boolean linearRegressionDetected = false;
    private BenchmarkExport.GcAnomalyMetrics[] gcAnomalies = new BenchmarkExport.GcAnomalyMetrics[0];
    private BenchmarkExport.CpuAnomalyMetrics[] cpuAnomalies = new BenchmarkExport.CpuAnomalyMetrics[0];
    private String anomalyReportSummary = "";
    
    // ==================== Additional fields for detailed analysis ====================
    private long[] allMeasurements;
    private int filteredOutliersCount;
    private String outlierDetectionMethod;
    private int forkNumber;
    private int forkCount;
    private boolean processIsolated;
    private Map<String, String> systemContext;

    // AUDIT-FIX A-2 + A-4: Campos de warmup e config adicionados ao JSON de saída.
    // Antes: warmup só era logado no console; preset/config não aparecia no JSON.
    private WarmupInfo warmupInfo;
    private ConfigSnapshot configSnapshot;

    // ==================== Constructors ====================

    public BenchmarkResult() {
        this.timestamp = Instant.now();  // AUDIT-FIX RC-2: UTC
        this.timingData = new TimingData();
        this.memoryMetrics = new MemoryMetrics();
        this.cpuMetrics = new CpuMetrics();
        this.gcMetrics = new GcMetrics();
        this.hardwareCounters = new HardwareCountersMetrics();
        this.throughput = new ThroughputMetrics();
    }
    
    // ==================== Getters / Setters ====================
    
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    
    public Instant getTimestamp() { return timestamp; }
    public void setTimestamp(Instant timestamp) { this.timestamp = timestamp; }
    
    public int getSampleCount() { return sampleCount; }
    public void setSampleCount(int sampleCount) { this.sampleCount = sampleCount; }
    
    public TimingData getTimingData() { return timingData; }
    public void setTimingData(TimingData timingData) { this.timingData = timingData; }
    
    public MemoryMetrics getMemoryMetrics() { return memoryMetrics; }
    public void setMemoryMetrics(MemoryMetrics memoryMetrics) { this.memoryMetrics = memoryMetrics; }
    public void setMemory(MemoryMetrics memoryMetrics) { this.memoryMetrics = memoryMetrics; }
    public MemoryMetrics getMemory() { return memoryMetrics; }
    
    public CpuMetrics getCpuMetrics() { return cpuMetrics; }
    public void setCpuMetrics(CpuMetrics cpuMetrics) { this.cpuMetrics = cpuMetrics; }
    public void setCpu(CpuMetrics cpuMetrics) { this.cpuMetrics = cpuMetrics; }
    public CpuMetrics getCpu() { return cpuMetrics; }
    
    public GcMetrics getGcMetrics() { return gcMetrics; }
    public void setGcMetrics(GcMetrics gcMetrics) { this.gcMetrics = gcMetrics; }
    
    public HardwareCountersMetrics getHardwareCounters() { return hardwareCounters; }
    public void setHardwareCounters(HardwareCountersMetrics hardwareCounters) { this.hardwareCounters = hardwareCounters; }
    
    public ThroughputMetrics getThroughput() { return throughput; }
    public void setThroughput(ThroughputMetrics throughput) { this.throughput = throughput; }
    
    public double getCvPercent() { return cvPercent; }
    public void setCvPercent(double cvPercent) { this.cvPercent = cvPercent; }
    
    public double getConfidenceInterval95() { return confidenceInterval95; }
    public void setConfidenceInterval95(double confidenceInterval95) { this.confidenceInterval95 = confidenceInterval95; }
    
    // ==================== Analysis-related getters/setters ====================
    
    public long[] getAllMeasurements() { return allMeasurements; }
    public void setAllMeasurements(long[] measurements) { this.allMeasurements = measurements; }
    
    public int getFilteredOutliersCount() { return filteredOutliersCount; }
    public void setFilteredOutliers(int count) { this.filteredOutliersCount = count; }
    public int getFilteredOutliers() { return filteredOutliersCount; }
    
    public String getOutlierDetectionMethod() { return outlierDetectionMethod; }
    public void setOutlierDetectionMethod(String method) { this.outlierDetectionMethod = method; }
    
    public int getForkNumber() { return forkNumber; }
    public void setForkNumber(int num) { this.forkNumber = num; }
    
    public int getForkCount() { return forkCount; }
    public void setForkCount(int count) { this.forkCount = count; }
    
    public boolean isProcessIsolated() { return processIsolated; }
    public void setProcessIsolated(boolean flag) { this.processIsolated = flag; }
    
    public Map<String, String> getSystemContext() { return systemContext; }
    public void setSystemContext(Map<String, String> context) { this.systemContext = context; }

    // AUDIT-FIX A-2: Warmup info no JSON
    public WarmupInfo getWarmupInfo() { return warmupInfo; }
    public void setWarmupInfo(WarmupInfo warmupInfo) { this.warmupInfo = warmupInfo; }

    // AUDIT-FIX A-4: Config snapshot no JSON
    public ConfigSnapshot getConfigSnapshot() { return configSnapshot; }
    public void setConfigSnapshot(ConfigSnapshot configSnapshot) { this.configSnapshot = configSnapshot; }
    
    public long getConfidenceIntervalLowerNs() { return confidenceIntervalLowerNs; }
    public long getConfidenceIntervalUpperNs() { return confidenceIntervalUpperNs; }
    public double getMarginOfErrorPercent() { return marginOfErrorPercent; }
    public void setConfidenceInterval(long lower, long upper, double moe) {
        this.confidenceIntervalLowerNs = lower;
        this.confidenceIntervalUpperNs = upper;
        this.marginOfErrorPercent = moe;
    }
    
    // ==================== Anomaly Analysis Getters/Setters ====================
    
    public boolean hasAnomalies() { return hasAnomalies; }
    public void setHasAnomalies(boolean has) { this.hasAnomalies = has; }
    
    public String getAnomalySeverity() { return anomalySeverity; }
    public void setAnomalySeverity(String severity) { this.anomalySeverity = severity; }
    
    public boolean hasDrift() { return hasDrift; }
    public void setHasDrift(boolean has) { this.hasDrift = has; }
    
    public String getDriftType() { return driftType; }
    public void setDriftType(String type) { this.driftType = type; }
    
    public double getDriftMagnitudePercent() { return driftMagnitudePercent; }
    public void setDriftMagnitudePercent(double magnitude) { this.driftMagnitudePercent = magnitude; }
    
    public double getMannKendallScore() { return mannKendallScore; }
    public void setMannKendallScore(double score) { this.mannKendallScore = score; }
    
    public double getPearsonCorrelation() { return pearsonCorrelation; }
    public void setPearsonCorrelation(double correlation) { this.pearsonCorrelation = correlation; }
    
    public boolean isMannKendallDetected() { return mannKendallDetected; }
    public void setMannKendallDetected(boolean detected) { this.mannKendallDetected = detected; }
    
    public boolean isLinearRegressionDetected() { return linearRegressionDetected; }
    public void setLinearRegressionDetected(boolean detected) { this.linearRegressionDetected = detected; }
    
    public BenchmarkExport.GcAnomalyMetrics[] getGcAnomalies() { return gcAnomalies; }
    public void setGcAnomalies(BenchmarkExport.GcAnomalyMetrics[] anomalies) { this.gcAnomalies = anomalies != null ? anomalies : new BenchmarkExport.GcAnomalyMetrics[0]; }
    
    public BenchmarkExport.CpuAnomalyMetrics[] getCpuAnomalies() { return cpuAnomalies; }
    public void setCpuAnomalies(BenchmarkExport.CpuAnomalyMetrics[] anomalies) { this.cpuAnomalies = anomalies != null ? anomalies : new BenchmarkExport.CpuAnomalyMetrics[0]; }
    
    public String getAnomalyReportSummary() { return anomalyReportSummary; }
    public void setAnomalyReportSummary(String summary) { this.anomalyReportSummary = summary != null ? summary : ""; }

    
    // ==================== Convenience Methods ====================
    
    public double getMeanNs() { return timingData.meanNs; }
    public void setMeanNs(double meanNs) { this.timingData.meanNs = meanNs; }
    
    public double getMedianNs() { return timingData.medianNs; }
    public void setMedianNs(double medianNs) { this.timingData.medianNs = medianNs; }
    
    public double getStdDevNs() { return timingData.stdDevNs; }
    public void setStdDevNs(double stdDevNs) { this.timingData.stdDevNs = stdDevNs; }
    
    public double getMinNs() { return timingData.minNs; }
    public void setMinNs(double minNs) { this.timingData.minNs = minNs; }
    
    public double getMaxNs() { return timingData.maxNs; }
    public void setMaxNs(double maxNs) { this.timingData.maxNs = maxNs; }
    
    // ==================== Export Methods ====================
    
    /**
     * Exporta resultado para JSON
     */
    public void exportJson(String filename) throws IOException {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try (FileWriter writer = new FileWriter(filename)) {
            gson.toJson(this, writer);
        }
    }
    
    @Override
    public String toString() {
        return "BenchmarkResult{" +
                "name='" + name + '\'' +
                ", timestamp=" + timestamp +
                ", meanNs=" + timingData.meanNs +
                ", cvPercent=" + cvPercent +
                ", sampleCount=" + sampleCount +
                '}';
    }
    
    // ==================== Nested Classes ====================

    /**
     * AUDIT-FIX A-2: Informações do warmup gravadas no JSON.
     * Antes apenas logado no console — agora rastreável por resultado.
     * Equivalente ao WarmupInfo do C#.
     */
    public static class WarmupInfo {
        public boolean isStable;
        public int iterationsExecuted;
        public long elapsedMs;
        public Double finalCvPercent;  // null se warmup fixo (não-adaptativo)
    }

    /**
     * AUDIT-FIX A-4: Snapshot dos parâmetros de configuração usados no benchmark.
     * Sem isso não é possível reproduzir o experimento apenas com o JSON.
     * Equivalente ao ConfigSnapshot do C#.
     */
    public static class ConfigSnapshot {
        public int warmupIterations;
        public int measurementIterations;
        public String outlierMethod;
        public boolean adaptiveWarmup;
        public boolean forceGc;
        public double targetCvPercent;
    }

    /**
     * Dados de timing em nanossegundos e milissegundos
     */
    public static class TimingData {
        public double meanNs;    // P1-003: Changed from long to double to match C# precision
        public double medianNs;
        public double stdDevNs;
        public double minNs;
        public double maxNs;
        
        public TimingData() {}
        
        public TimingData(long meanNs, long medianNs, long stdDevNs, long minNs, long maxNs) {
            this.meanNs = meanNs;
            this.medianNs = medianNs;
            this.stdDevNs = stdDevNs;
            this.minNs = minNs;
            this.maxNs = maxNs;
        }
        
        public double getMeanMs() { return meanNs / 1_000_000.0; }
        public double getMedianMs() { return medianNs / 1_000_000.0; }
        public double getStdDevMs() { return stdDevNs / 1_000_000.0; }
        public double getMinMs() { return minNs / 1_000_000.0; }
        public double getMaxMs() { return maxNs / 1_000_000.0; }
        
        // Getters
        public double getMeanNs() { return meanNs; }
        public double getMedianNs() { return medianNs; }
        public double getStdDevNs() { return stdDevNs; }
        public double getMinNs() { return minNs; }
        public double getMaxNs() { return maxNs; }
    }
    
    /**
     * Métricas de memória (em bytes)
     */
    public static class MemoryMetrics {
        @SerializedName("HeapUsed")
        public long heapUsedBytes;
        
        @SerializedName("HeapMax")
        public long heapMaxBytes;
        
        @SerializedName("NonHeapUsed")
        public long nonHeapUsedBytes;
        
        @SerializedName("RSS")
        public long rssBytes;  // Resident Set Size (delta: end - start)
        
        @SerializedName("PrivateMemory")
        public long privateMemoryBytes;  // Private memory (delta: end - start) — P1-002
        
        @SerializedName("PagedMemory")
        public long pagedMemoryBytes;  // Paged memory (delta: end - start) — P1-002
        
        public MemoryMetrics() {
            this.heapUsedBytes = 0;
            this.heapMaxBytes = 0;
            this.nonHeapUsedBytes = 0;
            this.rssBytes = 0;
            this.privateMemoryBytes = 0;
            this.pagedMemoryBytes = 0;
        }
        
        public MemoryMetrics(long rssBytes, long heapUsedBytes, long heapMaxBytes) {
            this.rssBytes = rssBytes;
            this.heapUsedBytes = heapUsedBytes;
            this.heapMaxBytes = heapMaxBytes;
            this.nonHeapUsedBytes = 0;
            this.privateMemoryBytes = 0;
            this.pagedMemoryBytes = 0;
        }
        
        public double getHeapUsedMb() { return heapUsedBytes / (1024.0 * 1024); }
        public double getHeapMaxMb() { return heapMaxBytes / (1024.0 * 1024); }
        public double getHeapMb() { return getHeapUsedMb(); }
        public double getNonHeapUsedMb() { return nonHeapUsedBytes / (1024.0 * 1024); }
        public double getRssMb() { return rssBytes / (1024.0 * 1024); }
        public double getPrivateMemoryMb() { return privateMemoryBytes / (1024.0 * 1024); }
        public double getPagedMemoryMb() { return pagedMemoryBytes / (1024.0 * 1024); }
        public long getTotalBytes() { return heapUsedBytes + nonHeapUsedBytes; }
        
        // Additional getters for C# compatibility
        public long getRssBytes() { return rssBytes; }
        public long getHeapBytes() { return heapUsedBytes; }
        public long getPrivateMemoryBytes() { return privateMemoryBytes; }  // P1-002
        public long getPagedMemoryBytes() { return pagedMemoryBytes; }  // P1-002
        public long getWorkingSetDeltaBytes() { return rssBytes; }  // RSS is working set approximation
    }
    
    /**
     * Métricas de CPU
     */
    public static class CpuMetrics {
        public long userTimeNs;
        public long systemTimeNs;
        public double cpuUsagePercent;
        
        public CpuMetrics() {}
        
        public CpuMetrics(double userTimeNs, double systemTimeNs, double cpuUsagePercent) {
            this.userTimeNs = (long) userTimeNs;
            this.systemTimeNs = (long) systemTimeNs;
            this.cpuUsagePercent = cpuUsagePercent;
        }
        
        public double getUserTimeMs() { return userTimeNs / 1_000_000.0; }
        public double getSystemTimeMs() { return systemTimeNs / 1_000_000.0; }
        public double getTotalTimeMs() { return (userTimeNs + systemTimeNs) / 1_000_000.0; }
        public double getCpuPercent() { return cpuUsagePercent; }
        
        // Additional getters for C# compatibility
        public double getTotalCpuTimeMs() { return getTotalTimeMs(); }
        public double getCpuUsagePercent() { return cpuUsagePercent; }
        public int getProcessorCount() { return Runtime.getRuntime().availableProcessors(); }
    }
    
    /**
     * Métricas de Garbage Collection
     */
    public static class GcMetrics {
        public long gen0Collections;
        public long gen0TimeMs;
        public long gen1Collections;
        public long gen1TimeMs;
        public long gen2Collections;
        public long gen2TimeMs;
        
        // Getters for C# compatibility
        public long getGen0Collections() { return gen0Collections; }
        public long getGen1Collections() { return gen1Collections; }
        public long getGen2Collections() { return gen2Collections; }
        public long getTotalCollections() { return gen0Collections + gen1Collections + gen2Collections; }
    }
    
    /**
     * Hardware Performance Counters (ciclos, instruções, cache, branches)
     * 
     * Coletados via:
     * - Linux: perf stat (PMU events)
     * - Windows: PDH + ThreadMXBean
     * - Todas plataformas: ThreadMXBean para CPU/user time
     */
    public static class HardwareCountersMetrics {
        public boolean available;

        // PMU counters
        public long cycles;
        public boolean isCyclesAvailable = false;
        public long instructions;
        public boolean isInstructionsAvailable = false;
        public double ipc;  // Instructions Per Cycle
        public double cpi;  // Cycles Per Instruction

        // FIX-3: PMU counters que requerem perf/privilégio são Long (nullable).
        // null = indisponível (falta de permissão ou plataforma); 0 real = medido e zero.
        // Nunca confundir ausência de permissão com zero genuíno.
        public Long cacheReferences;
        public boolean isCacheReferencesAvailable = false;

        public Long cacheMisses;
        public boolean isCacheMissesAvailable = false;

        public Long branchInstructions;
        public boolean isBranchInstructionsAvailable = false;

        public Long branchMisses;
        public boolean isBranchMissesAvailable = false;

        // System metrics
        public Long contextSwitches;  // null quando não disponível (ex: Windows sem ETW)
        public boolean isContextSwitchesAvailable = false;

        public long pageFaults;

        // CPU time metrics (ThreadMXBean)
        public long cpuTimeNanos;
        public long userTimeNanos;
        public long allocatedBytes;

        // Derived percentages
        public double cacheMissRate;
        public double branchMispredictionRate;
        public double l1CacheMissPercent;
        public double llcCacheMissPercent;

        // FIX-4: cpuTimePercent removido de hardwareCounters — fonte única é engineResult.cpu.cpuPercent.
        // Manter campo para não quebrar contrato de API; sempre null para evitar contradições.
        /** @deprecated Use engineResult.cpu.cpuPercent — fonte unificada de CPU%. */
        @Deprecated
        public Double cpuTimePercent = null;
        
        /** Diferença de Working Set (memória do processo) */
        public long workingSetDeltaBytes = 0;
        
        /** Linux: Contagem de CPU user-mode */
        public long linuxCpuUser = 0;
        
        /** Linux: Contagem de CPU system-mode */
        public long linuxCpuSystem = 0;
        
        /** Nota explicativa sobre disponibilidade/status dos contadores */
        public String note = "";
        
        /** Se está executando com privilégios de administrador */
        public boolean isRunningAsAdmin = false;
        
        /** Flags indicando quais contadores estão disponíveis (bitmask) */
        public int statusFlags = 0;
        
        public boolean isAvailable() { return available; }
        public void setAvailable(boolean available) { this.available = available; }
        
        public long getCycles() { return cycles; }
        public void setCycles(long cycles) { this.cycles = cycles; }
        public boolean isCyclesAvailable() { return isCyclesAvailable; }
        public void setCyclesAvailable(boolean v) { this.isCyclesAvailable = v; }

        public long getInstructions() { return instructions; }
        public void setInstructions(long instructions) { this.instructions = instructions; }
        public boolean isInstructionsAvailable() { return isInstructionsAvailable; }
        public void setInstructionsAvailable(boolean v) { this.isInstructionsAvailable = v; }
        
        public double getInstructionsPerCycle() { return ipc; }
        public void setInstructionsPerCycle(double ipc) { this.ipc = ipc; }
        
        public double getCyclesPerInstruction() { return cpi; }
        public void setCyclesPerInstruction(double cpi) { this.cpi = cpi; }
        
        public Long getCacheReferences() { return cacheReferences; }
        public void setCacheReferences(Long cacheReferences) { this.cacheReferences = cacheReferences; }
        public boolean isCacheReferencesAvailable() { return isCacheReferencesAvailable; }
        public void setCacheReferencesAvailable(boolean v) { this.isCacheReferencesAvailable = v; }

        public Long getCacheMisses() { return cacheMisses; }
        public void setCacheMisses(Long cacheMisses) { this.cacheMisses = cacheMisses; }
        public boolean isCacheMissesAvailable() { return isCacheMissesAvailable; }
        public void setCacheMissesAvailable(boolean v) { this.isCacheMissesAvailable = v; }

        public Long getBranchInstructions() { return branchInstructions; }
        public void setBranchInstructions(Long branchInstructions) { this.branchInstructions = branchInstructions; }
        public boolean isBranchInstructionsAvailable() { return isBranchInstructionsAvailable; }
        public void setBranchInstructionsAvailable(boolean v) { this.isBranchInstructionsAvailable = v; }

        public Long getBranchMisses() { return branchMisses; }
        public void setBranchMisses(Long branchMisses) { this.branchMisses = branchMisses; }
        public boolean isBranchMissesAvailable() { return isBranchMissesAvailable; }
        public void setBranchMissesAvailable(boolean v) { this.isBranchMissesAvailable = v; }

        public Long getContextSwitches() { return contextSwitches; }
        public void setContextSwitches(Long contextSwitches) { this.contextSwitches = contextSwitches; }
        public boolean isContextSwitchesAvailable() { return isContextSwitchesAvailable; }
        public void setContextSwitchesAvailable(boolean v) { this.isContextSwitchesAvailable = v; }
        
        public long getPageFaults() { return pageFaults; }
        public void setPageFaults(long pageFaults) { this.pageFaults = pageFaults; }
        
        public long getCpuTimeNanos() { return cpuTimeNanos; }
        public void setCpuTimeNanos(long cpuTimeNanos) { this.cpuTimeNanos = cpuTimeNanos; }
        
        public long getUserTimeNanos() { return userTimeNanos; }
        public void setUserTimeNanos(long userTimeNanos) { this.userTimeNanos = userTimeNanos; }
        
        public long getAllocatedBytes() { return allocatedBytes; }
        public void setAllocatedBytes(long allocatedBytes) { this.allocatedBytes = allocatedBytes; }
        
        public double getCacheMissRate() { return cacheMissRate; }
        public void setCacheMissRate(double cacheMissRate) { this.cacheMissRate = cacheMissRate; }
        
        public double getBranchMispredictionRate() { return branchMispredictionRate; }
        public void setBranchMispredictionRate(double branchMispredictionRate) { this.branchMispredictionRate = branchMispredictionRate; }
        
        // Status e diagnóstico (igual C#)
        /** @deprecated Use engineResult.cpu.cpuPercent — sempre retorna null. */
        @Deprecated
        public Double getCpuTimePercent() { return null; }
        /** @deprecated Ignorado — fonte única é engineResult.cpu.cpuPercent. */
        @Deprecated
        public void setCpuTimePercent(double cpuTimePercent) { this.cpuTimePercent = null; }
        
        public long getWorkingSetDeltaBytes() { return workingSetDeltaBytes; }
        public void setWorkingSetDeltaBytes(long workingSetDeltaBytes) { this.workingSetDeltaBytes = workingSetDeltaBytes; }
        
        public void setLinuxCpuUser(long linuxCpuUser) { this.linuxCpuUser = linuxCpuUser; }
        public void setLinuxCpuSystem(long linuxCpuSystem) { this.linuxCpuSystem = linuxCpuSystem; }
        
        public String getNote() { return note; }
        public void setNote(String note) { this.note = note != null ? note : ""; }
        
        public boolean getIsRunningAsAdmin() { return isRunningAsAdmin; }
        public void setIsRunningAsAdmin(boolean isRunningAsAdmin) { this.isRunningAsAdmin = isRunningAsAdmin; }
        
        public int getStatusFlags() { return statusFlags; }
        public void setStatusFlags(int statusFlags) { this.statusFlags = statusFlags; }
        
        // Convenience methods
        public double getCpuTimeMs() { return cpuTimeNanos / 1_000_000.0; }
        public double getUserTimeMs() { return userTimeNanos / 1_000_000.0; }
        public double getAllocatedMB() { return allocatedBytes / (1024.0 * 1024.0); }
        
        // C# compatibility
        public long getLinuxCpuUser() { return linuxCpuUser > 0 ? linuxCpuUser : userTimeNanos; }
        public long getLinuxCpuSystem() { return linuxCpuSystem > 0 ? linuxCpuSystem : (cpuTimeNanos - userTimeNanos); }
        
        @Override
        public String toString() {
            if (!available) return "Hardware Counters: Not Available";
            
            String ipcStr = ipc > 0 ? String.format("%.3f", ipc) : "N/A";
            String cpiStr = cpi > 0 ? String.format("%.3f", cpi) : "N/A";
            String cacheMissStr = cacheMissRate > 0 ? String.format("%.2f%%", cacheMissRate * 100) : "N/A";
            String branchMissStr = branchMispredictionRate > 0 ? String.format("%.2f%%", branchMispredictionRate * 100) : "N/A";
            return String.format("Hardware Counters(IPC=%s, CPI=%s, CPU%%=%.2f, CacheMiss=%s, BranchMiss=%s)", 
                ipcStr, cpiStr, cpuTimePercent, cacheMissStr, branchMissStr);
        }
    }
    
    /**
     * Métricas de Throughput
     */
    public static class ThroughputMetrics {
        public double opsPerSecond;
        public double opsPerMs;
        public double nsPerOp;
        
        // Getters
        public double getOpsPerSecond() { return opsPerSecond; }
        public double getOpsPerMs() { return opsPerMs; }
        public double getNsPerOp() { return nsPerOp; }
    }
}
