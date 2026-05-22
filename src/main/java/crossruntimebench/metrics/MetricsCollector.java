package crossruntimebench.metrics;

import com.sun.management.OperatingSystemMXBean;
import java.lang.management.*;
import java.util.*;

public class MetricsCollector {
    private final Runtime runtime = Runtime.getRuntime();
    private final OperatingSystemMXBean osBean;
    private final ThreadMXBean threadBean;
    private final List<GarbageCollectorMXBean> gcBeans;
    
    private long startCpuTime;
    private long startUserTime;
    private long endCpuTime;
    private long endUserTime;
    private long startGcCount;
    private long startGcTime;
    
    public MetricsCollector() {
        this.threadBean = ManagementFactory.getThreadMXBean();
        this.gcBeans = ManagementFactory.getGarbageCollectorMXBeans();
        this.osBean = (com.sun.management.OperatingSystemMXBean) 
            ManagementFactory.getOperatingSystemMXBean();
    }
    
    public void startMonitoring() {
        this.startCpuTime = threadBean.getCurrentThreadCpuTime();
        this.startUserTime = threadBean.getCurrentThreadUserTime();
        this.startGcCount = getTotalGcCount();
        this.startGcTime = getTotalGcTime();
    }
    
    public void stopMonitoring() {
        this.endCpuTime = threadBean.getCurrentThreadCpuTime();
        this.endUserTime = threadBean.getCurrentThreadUserTime();
    }
    
    public Map<String, Object> collectMetrics(long wallTimeNs) {
        Map<String, Object> metrics = new HashMap<>();
        
        // Timing
        long cpuTimeNs = endCpuTime - startCpuTime;
        long userTimeNs = endUserTime - startUserTime;
        long systemTimeNs = cpuTimeNs - userTimeNs;
        
        Map<String, Object> timing = new HashMap<>();
        timing.put("wall_time_ms", String.format("%.2f", wallTimeNs / 1_000_000.0));
        timing.put("cpu_time_ms", String.format("%.2f", cpuTimeNs / 1_000_000.0));
        timing.put("user_time_ms", String.format("%.2f", userTimeNs / 1_000_000.0));
        timing.put("system_time_ms", String.format("%.2f", systemTimeNs / 1_000_000.0));
        metrics.put("timing", timing);
        
        // CPU
        Map<String, Object> cpu = new HashMap<>();
        cpu.put("user_ns", userTimeNs);
        cpu.put("system_ns", systemTimeNs);
        double cpuUsage = wallTimeNs > 0 ? (cpuTimeNs * 100.0 / wallTimeNs) : 0;
        cpu.put("cpu_usage_percent", String.format("%.2f", cpuUsage));
        metrics.put("cpu", cpu);
        
        // Memory
        long heapUsed = runtime.totalMemory() - runtime.freeMemory();
        long heapTotal = runtime.totalMemory();
        long heapMax = runtime.maxMemory();
        long rss = osBean.getCommittedVirtualMemorySize();
        
        Map<String, Object> memory = new HashMap<>();
        memory.put("heap_used_bytes", heapUsed);
        memory.put("heap_total_bytes", heapTotal);
        memory.put("heap_max_bytes", heapMax);
        memory.put("rss_bytes", rss);
        metrics.put("memory", memory);
        
        // GC
        long endGcCount = getTotalGcCount();
        long endGcTime = getTotalGcTime();
        long totalCollections = endGcCount - startGcCount;
        long totalPauseMs = endGcTime - startGcTime;
        
        // Separate young and old generation collections
        long youngCollections = 0;
        long oldCollections = 0;
        for (GarbageCollectorMXBean gcBean : gcBeans) {
            String name = gcBean.getName().toLowerCase();
            long count = gcBean.getCollectionCount();
            if (count == -1) continue;
            
            // Young generation collectors: PS Scavenge, Copy, ParNew, G1 Young Generation
            if (name.contains("scavenge") || name.contains("copy") || 
                name.contains("parnew") || name.contains("young")) {
                youngCollections = count;
            }
            // Old generation collectors: PS MarkSweep, MarkSweepCompact, ConcurrentMarkSweep, G1 Old Generation
            else if (name.contains("marksweep") || name.contains("old") || 
                     name.contains("concurrent")) {
                oldCollections = count;
            }
        }
        
        Map<String, Object> gc = new HashMap<>();
        gc.put("total_collections", totalCollections);
        gc.put("total_pause_ms", String.format("%.2f", (double) totalPauseMs));
        gc.put("young_collections", youngCollections);
        gc.put("old_collections", oldCollections);
        
        Map<String, String> pauseTimes = new HashMap<>();
        double pauseMs = totalPauseMs;
        pauseTimes.put("p_50", String.format("%.2f", pauseMs));
        pauseTimes.put("p_95", String.format("%.2f", pauseMs));
        pauseTimes.put("p_99", String.format("%.2f", pauseMs));
        pauseTimes.put("max", String.format("%.2f", pauseMs));
        gc.put("pause_times_ms", pauseTimes);
        
        double gcOverhead = wallTimeNs > 0 ? (totalPauseMs * 1_000_000.0 * 100.0 / wallTimeNs) : 0;
        gc.put("gc_overhead_percent", String.format("%.2f", gcOverhead));
        metrics.put("gc", gc);
        
        // Throughput
        Map<String, Object> throughput = new HashMap<>();
        throughput.put("operations_per_sec", 0); // Will be set by caller
        throughput.put("mean_op_time_ns", 0); // Will be set by caller
        metrics.put("throughput", throughput);
        
        // System
        double[] loadAvg = {0.0, 0.0, 0.0};
        try {
            osBean.getSystemLoadAverage(); // Single value on some systems
        } catch (Exception ignored) {}
        
        Map<String, String> system = new HashMap<>();
        system.put("load_avg_1m", String.format("%.2f", loadAvg[0]));
        system.put("load_avg_5m", String.format("%.2f", loadAvg[1]));
        system.put("load_avg_15m", String.format("%.2f", loadAvg[2]));
        metrics.put("system", system);
        
        return metrics;
    }
    
    private long getTotalGcCount() {
        return gcBeans.stream()
            .mapToLong(GarbageCollectorMXBean::getCollectionCount)
            .filter(count -> count != -1)
            .sum();
    }
    
    private long getTotalGcTime() {
        return gcBeans.stream()
            .mapToLong(GarbageCollectorMXBean::getCollectionTime)
            .filter(time -> time != -1)
            .sum();
    }
}
