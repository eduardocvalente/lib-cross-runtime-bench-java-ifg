package crossruntimebench.metrics;

/**
 * Orquestra coleta de múltiplas métricas (CPU, Memória, Hardware Counters).
 * 
 * Responsabilidade: Agregar dados de vários coletores em uma única estrutura.
 * 
 * Uso recomendado para hardware counters:
 * <pre>
 * collector.captureHardwareBaseline();
 * // ... executar benchmark ...
 * HardwareCounters delta = collector.getHardwareCountersDelta();
 * </pre>
 */
public class SystemMetricsCollector {
    private final CpuMetricsCollector cpuCollector;
    private final MemoryMetricsCollector memoryCollector;
    private final HardwareCountersCollector hardwareCollector;

    public SystemMetricsCollector() {
        this.cpuCollector = new CpuMetricsCollector();
        this.memoryCollector = new MemoryMetricsCollector();
        this.hardwareCollector = new HardwareCountersCollector();
    }

    /** Coleta métricas de CPU */
    public double getCpuUsagePercent() {
        return cpuCollector.getCpuUsagePercent();
    }

    public long getProcessCpuTime() {
        return cpuCollector.getProcessCpuTime();
    }

    public int getAvailableProcessors() {
        return cpuCollector.getAvailableProcessors();
    }

    public double getSystemCpuLoad() {
        return cpuCollector.getSystemCpuLoad();
    }

    public double getProcessCpuLoad() {
        return cpuCollector.getProcessCpuLoad();
    }

    /** Coleta métricas de memória */
    public long getHeapUsed() {
        return memoryCollector.getHeapUsed();
    }

    public long getHeapMax() {
        return memoryCollector.getHeapMax();
    }

    public long getNonHeapUsed() {
        return memoryCollector.getNonHeapUsed();
    }

    public MemoryMetricsCollector.MemoryMetrics getMemoryMetrics() {
        return memoryCollector.collect();
    }

    public void forceGc() {
        memoryCollector.forceGc();
    }

    /** 
     * Captura baseline dos hardware counters antes do benchmark.
     * Chamar antes de executar o código a ser medido.
     */
    public void captureHardwareBaseline() {
        hardwareCollector.captureBaseline();
    }
    
    /**
     * Coleta delta dos hardware counters desde o baseline.
     * Chamar após executar o código a ser medido.
     * 
     * @return Contadores com diferença desde captureHardwareBaseline()
     */
    public HardwareCountersCollector.HardwareCounters getHardwareCountersDelta() {
        return hardwareCollector.collectDelta();
    }
    
    /** Coleta contadores de hardware (snapshot atual) */
    public HardwareCountersCollector.HardwareCounters getHardwareCounters() {
        return hardwareCollector.collect();
    }

    public boolean isHardwareCountersAvailable() {
        return hardwareCollector.isPlatformAvailable();
    }
    
    /**
     * Executa runnable com coleta de hardware counters.
     * Captura baseline, executa, e retorna delta.
     * 
     * @param benchmark Código a ser medido
     * @return Hardware counters coletados durante a execução
     */
    public HardwareCountersCollector.HardwareCounters runWithHardwareCounters(Runnable benchmark) {
        return hardwareCollector.runWithCollection(benchmark);
    }
    
    /**
     * Fecha recursos alocados (ex: handles PDH do Windows)
     */
    public void close() {
        hardwareCollector.close();
    }
}
