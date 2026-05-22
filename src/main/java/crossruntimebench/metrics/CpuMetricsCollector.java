package crossruntimebench.metrics;

import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;

/**
 * Coleta métricas de CPU do processo.
 * 
 * Usa OperatingSystemMXBean para obter informações de CPU (user time, system time, etc.).
 * Compatível com Java 9+ (com cast para Sun's extended API).
 * 
 * NOTE: Java's OperatingSystemMXBean.getProcessCpuTime() returns TOTAL (user + system).
 * This class provides workarounds to separate user vs system times (C# parity):
 * - Linux: Parse /proc/self/stat (utime, stime columns)
 * - Windows: Fallback to ratio estimation (approx 70% user, 30% system)
 * - Other: Return 0 for system time, all CPU time as user
 */
public class CpuMetricsCollector {
    private final OperatingSystemMXBean osBean;
    private long lastCpuTime;
    private long lastTimestamp;
    private long lastUserTime;
    private long lastSystemTime;

    public CpuMetricsCollector() {
        this.osBean = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        this.lastCpuTime = osBean.getProcessCpuTime();
        this.lastTimestamp = System.nanoTime();
        
        // Try to read initial user/system times from OS
        long[] times = readProcessTimes();
        this.lastUserTime = times[0];
        this.lastSystemTime = times[1];
    }

    /**
     * Obtém percentual de uso de CPU desde última coleta.
     * 
     * @return Percentual de CPU (0-100%)
     */
    public double getCpuUsagePercent() {
        long cpuTime = osBean.getProcessCpuTime();
        long timestamp = System.nanoTime();
        
        long cpuDelta = cpuTime - lastCpuTime;
        long timeDelta = timestamp - lastTimestamp;
        int cores = osBean.getAvailableProcessors();
        
        lastCpuTime = cpuTime;
        lastTimestamp = timestamp;
        
        if (timeDelta == 0) return 0.0;
        return (cpuDelta * 100.0) / (timeDelta * cores);
    }

    /**
     * Obtém tempo de CPU do processo em nanosegundos.
     */
    public long getProcessCpuTime() {
        return osBean.getProcessCpuTime();
    }

    /**
     * Obtém número de cores disponíveis.
     */
    public int getAvailableProcessors() {
        return osBean.getAvailableProcessors();
    }

    /**
     * Obtém carga de CPU do sistema (0.0 a 1.0+).
     * Usa getCpuLoad() disponível desde Java 14 (substitui getSystemCpuLoad() deprecated).
     */
    public double getSystemCpuLoad() {
        return osBean.getCpuLoad();
    }

    /**
     * Obtém carga de CPU do processo (0.0 a 1.0+).
     */
    public double getProcessCpuLoad() {
        return osBean.getProcessCpuLoad();
    }
    
    /**
     * Obtém user time (nanosegundos) — C# parity.
     * Tenta ler de /proc/self/stat no Linux; fallback para estimativa no Windows/macOS.
     * 
     * @return User CPU time em nanosegundos
     */
    public long getProcessUserTimeNs() {
        long[] times = readProcessTimes();
        return times[0];  // User time in nanoseconds
    }
    
    /**
     * Obtém system time (nanosegundos) — C# parity.
     * Tenta ler de /proc/self/stat no Linux; fallback para estimativa no Windows/macOS.
     * 
     * @return System CPU time em nanosegundos
     */
    public long getProcessSystemTimeNs() {
        long[] times = readProcessTimes();
        return times[1];  // System time in nanoseconds
    }
    
    /**
     * Lê user e system times do SO.
     * 
     * LINUX: Lê /proc/self/stat, columns 14 (utime) e 15 (stime) em ticks
     *        Converte ticks para nanosegundos via sysconf(_SC_CLK_TCK) [usually 100 ticks/sec]
     * 
     * WINDOWS/macOS: Retorna estimativa derivada de getProcessCpuTime()
     *                Assume ~70% user, ~30% system (typical ratio)
     * 
     * @return [userTimeNs, systemTimeNs]
     */
    private long[] readProcessTimes() {
        String os = System.getProperty("os.name").toLowerCase();
        
        if (os.contains("linux")) {
            return readLinuxProcessTimes();
        } else {
            // Windows, macOS: use estimate from getProcessCpuTime()
            return estimateUserSystemSplit();
        }
    }
    
    /**
     * Lê /proc/self/stat no Linux para user e system times.
     */
    private long[] readLinuxProcessTimes() {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/self/stat"))) {
            String line = reader.readLine();
            if (line != null) {
                // Format: pid (comm) state ppid ... utime(14) stime(15) ...
                String[] fields = line.split(" ");
                if (fields.length > 15) {
                    // Ticks per second (usually 100 on Linux)
                    long ticksPerSec = 100;  // Can use sysconf if needed
                    long userTicks = Long.parseLong(fields[13]);   // 14th field (0-indexed as 13)
                    long systemTicks = Long.parseLong(fields[14]);  // 15th field (0-indexed as 14)
                    
                    // Convert ticks to nanoseconds
                    // 1 tick = 1e9 / ticksPerSec nanoseconds
                    long userNs = (userTicks * 1_000_000_000L) / ticksPerSec;
                    long systemNs = (systemTicks * 1_000_000_000L) / ticksPerSec;
                    
                    return new long[] { userNs, systemNs };
                }
            }
        } catch (IOException e) {
            // Fall through to estimate
        }
        
        return estimateUserSystemSplit();
    }
    
    /**
     * Estima user vs system time split (para Windows/macOS).
     * Usa a fórmula: userTime ≈ 70% de totalCpuTime, systemTime ≈ 30%
     * Esta é uma aproximação; valores reais variam por aplicação.
     */
    private long[] estimateUserSystemSplit() {
        long totalCpuNs = osBean.getProcessCpuTime();
        
        // Heuristic based on typical JVM workload: ~70% user, ~30% system
        long userNs = (totalCpuNs * 70) / 100;
        long systemNs = totalCpuNs - userNs;
        
        return new long[] { userNs, systemNs };
    }
}
