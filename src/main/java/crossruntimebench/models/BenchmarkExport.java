package crossruntimebench.models;

import com.google.gson.annotations.SerializedName;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Estrutura de exportação JSON que espelha exatamente o formato do C#.
 * Usa classes tipadas (não HashMap) para garantir paridade total do JSON.
 * 
 * Campos usam @SerializedName para garantir mesmo nome no JSON que C#
 * (System.Text.Json usa PascalCase por padrão).
 */
public class BenchmarkExport {
    
    @SerializedName("ExportDate")
    private String exportDate;
    
    @SerializedName("BenchmarkName")
    private String benchmarkName;
    
    @SerializedName("Metrics")
    private ExportMetrics metrics;
    
    @SerializedName("Environment")
    private ExportEnvironment environment;
    
    public BenchmarkExport() {
        this.exportDate = formatTimestamp();
        this.metrics = new ExportMetrics();
        this.environment = new ExportEnvironment();
    }
    
    public BenchmarkExport(String benchmarkName, BenchmarkResult result) {
        this.exportDate = formatTimestamp();
        this.benchmarkName = benchmarkName != null ? benchmarkName : "unnamed_benchmark";
        this.metrics = new ExportMetrics();
        this.environment = ExportEnvironment.capture();
        
        buildMetricsFromResult(result);
    }
    
    private static String formatTimestamp() {
        return LocalDateTime.now(ZoneOffset.UTC)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSSS'Z'"));
    }
    
    private void buildMetricsFromResult(BenchmarkResult result) {
        // Timing
        metrics.timing = new TimingMetrics();
        metrics.timing.meanNs = result.getTimingData().getMeanNs();
        metrics.timing.medianNs = result.getTimingData().getMedianNs();
        metrics.timing.stddevNs = result.getTimingData().getStdDevNs();
        metrics.timing.minNs = result.getTimingData().getMinNs();
        metrics.timing.maxNs = result.getTimingData().getMaxNs();
        metrics.timing.sampleCount = result.getSampleCount();
        metrics.timing.cvPercent = result.getCvPercent();
        metrics.timing.computeMsFields(); // Calcula campos ms conforme spec v1.0
        
        // TimingData
        metrics.timingData = new TimingDataMetrics();
        metrics.timingData.meanNs = (long)result.getTimingData().getMeanNs();
        metrics.timingData.medianNs = (long)result.getTimingData().getMedianNs();
        metrics.timingData.stddevNs = (long)result.getTimingData().getStdDevNs();
        metrics.timingData.minNs = (long)result.getTimingData().getMinNs();
        metrics.timingData.maxNs = (long)result.getTimingData().getMaxNs();
        metrics.timingData.meanMs = result.getTimingData().getMeanMs();
        metrics.timingData.medianMs = result.getTimingData().getMedianMs();
        metrics.timingData.computeMsFields(); // Calcula campos ms conforme spec v1.0
        
        // Throughput
        if (result.getThroughput() != null) {
            metrics.throughput = new ThroughputMetrics();
            metrics.throughput.opsPerSecond = result.getThroughput().getOpsPerSecond();
        }
        
        // Memory
        if (result.getMemory() != null) {
            metrics.memory = new MemoryExportMetrics();
            metrics.memory.rssBytes = result.getMemory().getRssBytes();
            metrics.memory.heapBytes = result.getMemory().getHeapBytes();
            metrics.memory.totalBytes = result.getMemory().getTotalBytes();
            metrics.memory.privateMemoryBytes = result.getMemory().getPrivateMemoryBytes();
            metrics.memory.pagedMemoryBytes = result.getMemory().getPagedMemoryBytes();
            metrics.memory.managedMemoryBytes = result.getMemory().getHeapBytes();
            metrics.memory.timestampUtc = formatTimestamp();
            metrics.memory.computeFormattedFields(); // Calcula campos formatados conforme spec v1.0
        }
        
        // CPU
        if (result.getCpu() != null) {
            metrics.cpu = new CpuExportMetrics();
            metrics.cpu.userTimeMs = result.getCpu().getUserTimeMs();
            metrics.cpu.systemTimeMs = result.getCpu().getSystemTimeMs();
            metrics.cpu.totalCpuTimeMs = result.getCpu().getTotalCpuTimeMs();
            metrics.cpu.cpuUsagePercent = result.getCpu().getCpuUsagePercent();
            metrics.cpu.processorCount = Runtime.getRuntime().availableProcessors();
            metrics.cpu.timestampUtc = formatTimestamp();
        }
        
        // GC
        if (result.getGcMetrics() != null) {
            metrics.gc = new GcExportMetrics();
            metrics.gc.gen0Collections = (int) result.getGcMetrics().getGen0Collections();
            metrics.gc.gen1Collections = (int) result.getGcMetrics().getGen1Collections();
            metrics.gc.gen2Collections = (int) result.getGcMetrics().getGen2Collections();
            metrics.gc.totalCollections = (int) result.getGcMetrics().getTotalCollections();
            metrics.gc.heapSizeBytes = result.getMemory() != null ? result.getMemory().getHeapBytes() : 0;
            metrics.gc.totalMemoryBytes = result.getMemory() != null ? result.getMemory().getTotalBytes() : 0;
            metrics.gc.timestampUtc = formatTimestamp();
            metrics.gc.computeFormattedFields(); // Calcula campo formatado conforme spec v1.0
        }
        
        // Hardware Counters
        if (result.getHardwareCounters() != null) {
            var hw = result.getHardwareCounters();
            metrics.hardwareCounters = new HardwareCountersExportMetrics();
            
            // Campos nullable: passar null se não disponível (será omitido do JSON)
            metrics.hardwareCounters.cycles = hw.getCycles() > 0 ? hw.getCycles() : null;
            metrics.hardwareCounters.instructions = hw.getInstructions() > 0 ? hw.getInstructions() : null;
            metrics.hardwareCounters.cyclesPerInstruction = hw.getCyclesPerInstruction() > 0 ? hw.getCyclesPerInstruction() : null;
            metrics.hardwareCounters.instructionsPerCycle = hw.getInstructionsPerCycle() > 0 ? hw.getInstructionsPerCycle() : null;
            metrics.hardwareCounters.cpuTimePercent = hw.getCpuTimePercent();
            // Linux-only: passar null se zero
            metrics.hardwareCounters.linuxCpuUser = hw.getLinuxCpuUser() > 0 ? hw.getLinuxCpuUser() : null;
            metrics.hardwareCounters.linuxCpuSystem = hw.getLinuxCpuSystem() > 0 ? hw.getLinuxCpuSystem() : null;
            metrics.hardwareCounters.workingSetDeltaBytes = hw.getWorkingSetDeltaBytes();
            // Cache: passar null se zero
            metrics.hardwareCounters.cacheReferences = hw.getCacheReferences() > 0 ? hw.getCacheReferences() : null;
            metrics.hardwareCounters.cacheMisses = hw.getCacheMisses() > 0 ? hw.getCacheMisses() : null;
            metrics.hardwareCounters.cacheMissRate = hw.getCacheMissRate() > 0 ? hw.getCacheMissRate() : null;
            // Branch: passar null se zero
            metrics.hardwareCounters.branchInstructions = hw.getBranchInstructions() > 0 ? hw.getBranchInstructions() : null;
            metrics.hardwareCounters.branchMisses = hw.getBranchMisses() > 0 ? hw.getBranchMisses() : null;
            metrics.hardwareCounters.branchMispredictionRate = hw.getBranchMispredictionRate() > 0 ? hw.getBranchMispredictionRate() : null;
            // Context switches: null se zero
            metrics.hardwareCounters.contextSwitches = hw.getContextSwitches() > 0 ? hw.getContextSwitches() : null;
            metrics.hardwareCounters.pageFaults = hw.getPageFaults();
            metrics.hardwareCounters.allocatedBytes = hw.getAllocatedBytes();
            metrics.hardwareCounters.isAvailable = hw.isAvailable();
            String note = hw.getNote();
            metrics.hardwareCounters.note = (note != null && !note.isEmpty()) ? note : null;
        }
        
        // All measurements
        metrics.allMeasurementsNs = result.getAllMeasurements();
        metrics.filteredOutliers = result.getFilteredOutliersCount();
        metrics.outlierDetectionMethod = result.getOutlierDetectionMethod() != null 
            ? result.getOutlierDetectionMethod() : "IQR";
        metrics.isProcessIsolated = result.isProcessIsolated();
        metrics.forkNumber = result.getForkNumber();
        metrics.forkCount = result.getForkCount();
        
        // Quality section (conforme spec v1.0)
        metrics.quality = new QualityMetrics();
        metrics.quality.cvPercent = result.getCvPercent();
        metrics.quality.sampleCount = result.getSampleCount();
        metrics.quality.outliersRemoved = result.getFilteredOutliersCount();
        metrics.quality.outlierDetectionMethod = result.getOutlierDetectionMethod() != null 
            ? result.getOutlierDetectionMethod() : "IQR";
        metrics.quality.interpretation = getCvInterpretation(result.getCvPercent());
        metrics.quality.processIsolated = result.isProcessIsolated();
        metrics.quality.forkNumber = result.getForkNumber();
        metrics.quality.forkCount = result.getForkCount();
        
        // Confidence Interval section (conforme spec v1.0)
        metrics.confidenceInterval = new ConfidenceIntervalMetrics();
        metrics.confidenceInterval.lowerNs = result.getConfidenceIntervalLowerNs();
        metrics.confidenceInterval.upperNs = result.getConfidenceIntervalUpperNs();
        metrics.confidenceInterval.marginOfErrorPercent = result.getMarginOfErrorPercent();
        metrics.confidenceInterval.confidenceLevel = 0.95;
        metrics.confidenceInterval.computeMsFields(); // Calcula campos ms conforme spec v1.0
        
        // Anomaly Analysis section (novo v2.0)
        metrics.anomalyAnalysis = new AnomalyAnalysisMetrics();
        metrics.anomalyAnalysis.hasAnomalies = result.hasAnomalies();
        metrics.anomalyAnalysis.severity = result.getAnomalySeverity();
        metrics.anomalyAnalysis.summary = result.getAnomalyReportSummary();
        
        // Drift metrics
        metrics.anomalyAnalysis.drift = new DriftMetrics();
        metrics.anomalyAnalysis.drift.hasDrift = result.hasDrift();
        metrics.anomalyAnalysis.drift.driftType = result.getDriftType();
        metrics.anomalyAnalysis.drift.magnitudePercent = result.getDriftMagnitudePercent();
        metrics.anomalyAnalysis.drift.mannKendallScore = result.getMannKendallScore();
        metrics.anomalyAnalysis.drift.pearsonCorrelation = result.getPearsonCorrelation();
        metrics.anomalyAnalysis.drift.mannKendallDetected = result.isMannKendallDetected();
        metrics.anomalyAnalysis.drift.linearRegressionDetected = result.isLinearRegressionDetected();
        
        // GC anomalies
        metrics.anomalyAnalysis.gcAnomalies = new GcAnomalyMetrics[0];
        if (result.getGcAnomalies() != null && result.getGcAnomalies().length > 0) {
            metrics.anomalyAnalysis.gcAnomalies = result.getGcAnomalies();
        }
        
        // CPU anomalies
        metrics.anomalyAnalysis.cpuAnomalies = new CpuAnomalyMetrics[0];
        if (result.getCpuAnomalies() != null && result.getCpuAnomalies().length > 0) {
            metrics.anomalyAnalysis.cpuAnomalies = result.getCpuAnomalies();
        }
    }
    
    /**
     * Retorna interpretação do CV% conforme spec: EXCELLENT, GOOD, FAIR, POOR
     */
    private static String getCvInterpretation(double cvPercent) {
        if (cvPercent < 2.0) return "EXCELLENT";
        if (cvPercent < 5.0) return "GOOD";
        if (cvPercent < 10.0) return "FAIR";
        return "POOR";
    }
    
    // Getters/Setters
    public String getExportDate() { return exportDate; }
    public void setExportDate(String exportDate) { this.exportDate = exportDate; }
    
    public String getBenchmarkName() { return benchmarkName; }
    public void setBenchmarkName(String benchmarkName) { this.benchmarkName = benchmarkName; }
    
    public ExportMetrics getMetrics() { return metrics; }
    public void setMetrics(ExportMetrics metrics) { this.metrics = metrics; }
    
    public ExportEnvironment getEnvironment() { return environment; }
    public void setEnvironment(ExportEnvironment environment) { this.environment = environment; }
    
    // ==================== Classes internas (igual C#) ====================
    
    public static class ExportMetrics {
        @SerializedName("Timing")
        public TimingMetrics timing = new TimingMetrics();
        
        @SerializedName("TimingData")
        public TimingDataMetrics timingData = new TimingDataMetrics();
        
        @SerializedName("Throughput")
        public ThroughputMetrics throughput = new ThroughputMetrics();
        
        @SerializedName("Quality")
        public QualityMetrics quality = new QualityMetrics();
        
        @SerializedName("Memory")
        public MemoryExportMetrics memory = new MemoryExportMetrics();
        
        @SerializedName("Cpu")
        public CpuExportMetrics cpu = new CpuExportMetrics();
        
        @SerializedName("Gc")
        public GcExportMetrics gc = new GcExportMetrics();
        
        @SerializedName("HardwareCounters")
        public HardwareCountersExportMetrics hardwareCounters = new HardwareCountersExportMetrics();
        
        @SerializedName("ConfidenceInterval")
        public ConfidenceIntervalMetrics confidenceInterval = new ConfidenceIntervalMetrics();
        
        @SerializedName("AnomalyAnalysis")
        public AnomalyAnalysisMetrics anomalyAnalysis = new AnomalyAnalysisMetrics();
        
        @SerializedName("AllMeasurementsNs")
        public long[] allMeasurementsNs;
        
        @SerializedName("FilteredOutliers")
        public int filteredOutliers;
        
        @SerializedName("OutlierDetectionMethod")
        public String outlierDetectionMethod = "IQR";
        
        @SerializedName("IsProcessIsolated")
        public boolean isProcessIsolated;
        
        @SerializedName("ForkNumber")
        public int forkNumber;
        
        @SerializedName("ForkCount")
        public int forkCount = 1;
        
        @SerializedName("Notes")
        public String notes;
    }
    
    public static class QualityMetrics {
        @SerializedName("CvPercent")
        public double cvPercent;
        
        @SerializedName("SampleCount")
        public int sampleCount;
        
        @SerializedName("OutliersRemoved")
        public int outliersRemoved;
        
        @SerializedName("OutlierDetectionMethod")
        public String outlierDetectionMethod = "IQR";
        
        @SerializedName("Interpretation")
        public String interpretation = "GOOD";
        
        @SerializedName("ProcessIsolated")
        public boolean processIsolated;
        
        @SerializedName("ForkNumber")
        public int forkNumber;
        
        @SerializedName("ForkCount")
        public int forkCount = 1;
    }
    
    public static class ConfidenceIntervalMetrics {
        @SerializedName("LowerNs")
        public double lowerNs;
        
        @SerializedName("UpperNs")
        public double upperNs;
        
        // Campos em milissegundos conforme spec v1.0
        @SerializedName("LowerMs")
        public double lowerMs;
        
        @SerializedName("UpperMs")
        public double upperMs;
        
        @SerializedName("MarginOfErrorPercent")
        public double marginOfErrorPercent;
        
        @SerializedName("ConfidenceLevel")
        public double confidenceLevel = 0.95;
        
        /** Calcula campos Ms a partir de Ns */
        public void computeMsFields() {
            this.lowerMs = lowerNs / 1_000_000.0;
            this.upperMs = upperNs / 1_000_000.0;
        }
    }
    
    /**
     * Seção AnomalyAnalysis - Análise automática de anomalias (v2.0)
     */
    public static class AnomalyAnalysisMetrics {
        @SerializedName("HasAnomalies")
        public boolean hasAnomalies = false;
        
        @SerializedName("Severity")
        public String severity = "None";
        
        @SerializedName("Summary")
        public String summary = "";
        
        @SerializedName("Drift")
        public DriftMetrics drift = new DriftMetrics();
        
        @SerializedName("GcAnomalies")
        public GcAnomalyMetrics[] gcAnomalies = new GcAnomalyMetrics[0];
        
        @SerializedName("CpuAnomalies")
        public CpuAnomalyMetrics[] cpuAnomalies = new CpuAnomalyMetrics[0];
    }
    
    /**
     * Métricas de drift temporal
     */
    public static class DriftMetrics {
        @SerializedName("HasDrift")
        public boolean hasDrift = false;
        
        @SerializedName("DriftType")
        public String driftType = "None";
        
        @SerializedName("MagnitudePercent")
        public double magnitudePercent = 0;
        
        @SerializedName("MannKendallScore")
        public double mannKendallScore = 0;
        
        @SerializedName("PearsonCorrelation")
        public double pearsonCorrelation = 0;
        
        @SerializedName("MannKendallDetected")
        public boolean mannKendallDetected = false;
        
        @SerializedName("LinearRegressionDetected")
        public boolean linearRegressionDetected = false;
    }
    
    /**
     * Métricas de anomalias de GC
     */
    public static class GcAnomalyMetrics {
        @SerializedName("Type")
        public String type;
        
        @SerializedName("Severity")
        public String severity;
        
        @SerializedName("Description")
        public String description;
        
        @SerializedName("AffectedIterations")
        public int[] affectedIterations;
    }
    
    /**
     * Métricas de anomalias de CPU
     */
    public static class CpuAnomalyMetrics {
        @SerializedName("Type")
        public String type;
        
        @SerializedName("Severity")
        public String severity;
        
        @SerializedName("Description")
        public String description;
        
        @SerializedName("CvPercent")
        public double cvPercent;
    }
    
    public static class TimingMetrics {
        @SerializedName("MeanNs")
        public double meanNs;
        
        @SerializedName("MedianNs")
        public double medianNs;
        
        @SerializedName("StddevNs")
        public double stddevNs;
        
        @SerializedName("MinNs")
        public double minNs;
        
        @SerializedName("MaxNs")
        public double maxNs;
        
        // Campos em milissegundos conforme spec v1.0
        @SerializedName("MeanMs")
        public double meanMs;
        
        @SerializedName("MedianMs")
        public double medianMs;
        
        @SerializedName("StdDevMs")
        public double stdDevMs;
        
        @SerializedName("MinMs")
        public double minMs;
        
        @SerializedName("MaxMs")
        public double maxMs;
        
        @SerializedName("SampleCount")
        public int sampleCount;
        
        @SerializedName("CvPercent")
        public double cvPercent;
        
        /** Calcula campos Ms a partir de Ns */
        public void computeMsFields() {
            this.meanMs = meanNs / 1_000_000.0;
            this.medianMs = medianNs / 1_000_000.0;
            this.stdDevMs = stddevNs / 1_000_000.0;
            this.minMs = minNs / 1_000_000.0;
            this.maxMs = maxNs / 1_000_000.0;
        }
    }
    
    public static class TimingDataMetrics {
        @SerializedName("MeanNs")
        public long meanNs;
        
        @SerializedName("MedianNs")
        public long medianNs;
        
        @SerializedName("StddevNs")
        public long stddevNs;
        
        @SerializedName("MinNs")
        public long minNs;
        
        @SerializedName("MaxNs")
        public long maxNs;
        
        // Campos em milissegundos conforme spec v1.0
        @SerializedName("MeanMs")
        public double meanMs;
        
        @SerializedName("MedianMs")
        public double medianMs;
        
        @SerializedName("StdDevMs")
        public double stdDevMs;
        
        @SerializedName("MinMs")
        public double minMs;
        
        @SerializedName("MaxMs")
        public double maxMs;
        
        /** Calcula campos Ms a partir de Ns */
        public void computeMsFields() {
            this.stdDevMs = stddevNs / 1_000_000.0;
            this.minMs = minNs / 1_000_000.0;
            this.maxMs = maxNs / 1_000_000.0;
        }
    }
    
    public static class ThroughputMetrics {
        @SerializedName("OpsPerSecond")
        public double opsPerSecond;
    }
    
    public static class MemoryExportMetrics {
        @SerializedName("rss_bytes")
        public long rssBytes;
        
        @SerializedName("heap_bytes")
        public long heapBytes;
        
        @SerializedName("total_bytes")
        public long totalBytes;
        
        @SerializedName("private_memory_bytes")
        public long privateMemoryBytes;
        
        @SerializedName("paged_memory_bytes")
        public long pagedMemoryBytes;
        
        @SerializedName("managed_memory_bytes")
        public long managedMemoryBytes;
        
        // Campos formatados conforme spec v1.0 (GB/MB/KB/B)
        @SerializedName("rss_formatted")
        public String rssFormatted;
        
        @SerializedName("heap_formatted")
        public String heapFormatted;
        
        @SerializedName("total_formatted")
        public String totalFormatted;
        
        @SerializedName("timestamp_utc")
        public String timestampUtc;
        
        /** Calcula campos formatados a partir dos bytes */
        public void computeFormattedFields() {
            this.rssFormatted = formatBytes(rssBytes);
            this.heapFormatted = formatBytes(heapBytes);
            this.totalFormatted = formatBytes(totalBytes);
        }
        
        private static String formatBytes(long bytes) {
            if (bytes >= 1_073_741_824) return String.format("%.2f GB", bytes / 1_073_741_824.0);
            if (bytes >= 1_048_576) return String.format("%.2f MB", bytes / 1_048_576.0);
            if (bytes >= 1_024) return String.format("%.2f KB", bytes / 1_024.0);
            return bytes + " B";
        }
    }
    
    public static class CpuExportMetrics {
        @SerializedName("UserTimeMs")
        public double userTimeMs;
        
        @SerializedName("SystemTimeMs")
        public double systemTimeMs;
        
        @SerializedName("TotalCpuTimeMs")
        public double totalCpuTimeMs;
        
        @SerializedName("CpuUsagePercent")
        public double cpuUsagePercent;
        
        @SerializedName("ProcessorCount")
        public int processorCount;
        
        @SerializedName("TimestampUtc")
        public String timestampUtc;
    }
    
    public static class GcExportMetrics {
        @SerializedName("Gen0Collections")
        public int gen0Collections;
        
        @SerializedName("Gen1Collections")
        public int gen1Collections;
        
        @SerializedName("Gen2Collections")
        public int gen2Collections;
        
        @SerializedName("TotalCollections")
        public int totalCollections;
        
        @SerializedName("HeapSizeBytes")
        public long heapSizeBytes;
        
        @SerializedName("TotalMemoryBytes")
        public long totalMemoryBytes;
        
        // Campo formatado conforme spec v1.0 (GB/MB/KB/B)
        @SerializedName("TotalHeapFormatted")
        public String totalHeapFormatted;
        
        @SerializedName("TimestampUtc")
        public String timestampUtc;
        
        /** Calcula campo formatado a partir dos bytes */
        public void computeFormattedFields() {
            this.totalHeapFormatted = formatBytes(heapSizeBytes);
        }
        
        private static String formatBytes(long bytes) {
            if (bytes >= 1_073_741_824) return String.format("%.2f GB", bytes / 1_073_741_824.0);
            if (bytes >= 1_048_576) return String.format("%.2f MB", bytes / 1_048_576.0);
            if (bytes >= 1_024) return String.format("%.2f KB", bytes / 1_024.0);
            return bytes + " B";
        }
    }
    
    public static class HardwareCountersExportMetrics {
        @SerializedName("Cycles")
        public Long cycles;
        
        @SerializedName("Instructions")
        public Long instructions;
        
        @SerializedName("CyclesPerInstruction")
        public Double cyclesPerInstruction;
        
        @SerializedName("InstructionsPerCycle")
        public Double instructionsPerCycle;
        
        @SerializedName("CpuTimePercent")
        public double cpuTimePercent;
        
        @SerializedName("LinuxCpuUser")
        public Long linuxCpuUser;
        
        @SerializedName("LinuxCpuSystem")
        public Long linuxCpuSystem;
        
        @SerializedName("WorkingSetDeltaBytes")
        public long workingSetDeltaBytes;
        
        @SerializedName("CacheReferences")
        public Long cacheReferences;
        
        @SerializedName("CacheMisses")
        public Long cacheMisses;
        
        @SerializedName("CacheMissRate")
        public Double cacheMissRate;
        
        @SerializedName("BranchInstructions")
        public Long branchInstructions;
        
        @SerializedName("BranchMisses")
        public Long branchMisses;
        
        @SerializedName("BranchMispredictionRate")
        public Double branchMispredictionRate;
        
        @SerializedName("ContextSwitches")
        public Long contextSwitches;
        
        @SerializedName("PageFaults")
        public long pageFaults;
        
        @SerializedName("AllocatedBytes")
        public long allocatedBytes;
        
        @SerializedName("IsAvailable")
        public boolean isAvailable;
        
        @SerializedName("Note")
        public String note;
    }
    
    public static class ExportEnvironment {
        @SerializedName("OsVersion")
        public String osVersion = "";
        
        @SerializedName("ProcessorCount")
        public int processorCount;
        
        @SerializedName("JvmVersion")
        public String jvmVersion = "";
        
        @SerializedName("MachineName")
        public String machineName = "";
        
        @SerializedName("TimestampUtc")
        public String timestampUtc;
        
        public static ExportEnvironment capture() {
            ExportEnvironment env = new ExportEnvironment();
            env.osVersion = System.getProperty("os.name") + " " + System.getProperty("os.version");
            env.processorCount = Runtime.getRuntime().availableProcessors();
            env.jvmVersion = System.getProperty("java.vendor") + " " + System.getProperty("java.version");
            env.machineName = System.getProperty("user.name") + "-machine";
            env.timestampUtc = LocalDateTime.now(ZoneOffset.UTC)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSSS'Z'"));
            return env;
        }
    }
}