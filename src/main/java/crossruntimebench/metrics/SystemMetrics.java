package crossruntimebench.metrics;

/**
 * Snapshot de métricas do sistema (CPU, Memory, GC) durante um benchmark.
 * Simples estrutura de dados para encapsular coleta do SystemMetricsCollector.
 * 
 * Equivalente ao SystemMetrics.cs do projeto C#.
 */
public class SystemMetrics {
    
    private double userTimeMs;
    private double systemTimeMs;
    private long rssBytes;
    private long heapBytes;
    private int gen0Collections;
    private int gen1Collections;
    private int gen2Collections;
    private double cpuPercent;
    
    // Construtor padrão
    public SystemMetrics() {}
    
    // Construtor completo
    public SystemMetrics(double userTimeMs, double systemTimeMs, long rssBytes, 
                         long heapBytes, int gen0Collections, int gen1Collections,
                         int gen2Collections, double cpuPercent) {
        this.userTimeMs = userTimeMs;
        this.systemTimeMs = systemTimeMs;
        this.rssBytes = rssBytes;
        this.heapBytes = heapBytes;
        this.gen0Collections = gen0Collections;
        this.gen1Collections = gen1Collections;
        this.gen2Collections = gen2Collections;
        this.cpuPercent = cpuPercent;
    }
    
    // Getters
    public double getUserTimeMs() { return userTimeMs; }
    public double getSystemTimeMs() { return systemTimeMs; }
    public long getRssBytes() { return rssBytes; }
    public long getHeapBytes() { return heapBytes; }
    public int getGen0Collections() { return gen0Collections; }
    public int getGen1Collections() { return gen1Collections; }
    public int getGen2Collections() { return gen2Collections; }
    public double getCpuPercent() { return cpuPercent; }
    
    // Setters
    public void setUserTimeMs(double userTimeMs) { this.userTimeMs = userTimeMs; }
    public void setSystemTimeMs(double systemTimeMs) { this.systemTimeMs = systemTimeMs; }
    public void setRssBytes(long rssBytes) { this.rssBytes = rssBytes; }
    public void setHeapBytes(long heapBytes) { this.heapBytes = heapBytes; }
    public void setGen0Collections(int gen0Collections) { this.gen0Collections = gen0Collections; }
    public void setGen1Collections(int gen1Collections) { this.gen1Collections = gen1Collections; }
    public void setGen2Collections(int gen2Collections) { this.gen2Collections = gen2Collections; }
    public void setCpuPercent(double cpuPercent) { this.cpuPercent = cpuPercent; }
    
    // Métodos de conveniência
    public double getTotalTimeMs() {
        return userTimeMs + systemTimeMs;
    }
    
    public long getTotalCollections() {
        return gen0Collections + gen1Collections + gen2Collections;
    }
    
    public double getHeapMb() {
        return heapBytes / (1024.0 * 1024.0);
    }
    
    public double getRssMb() {
        return rssBytes / (1024.0 * 1024.0);
    }
    
    @Override
    public String toString() {
        return String.format(
            "SystemMetrics{cpu=%.2f%%, userTime=%.2fms, sysTime=%.2fms, heap=%.2fMB, gc=%d}",
            cpuPercent, userTimeMs, systemTimeMs, getHeapMb(), getTotalCollections()
        );
    }
}
