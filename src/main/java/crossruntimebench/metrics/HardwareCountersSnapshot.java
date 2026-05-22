package crossruntimebench.metrics;

/**
 * Snapshot de contadores de hardware em um ponto específico no tempo.
 * Equivalente ao HardwareCountersSnapshot.cs do C#.
 * 
 * Captura tanto valores instantâneos quanto deltas (diferenciais) para
 * análise de comportamento durante a execução de benchmarks.
 */
public class HardwareCountersSnapshot {
    
    // ==================== Identificadores de Processo ====================
    private long processHandle;
    private int processId;
    private int threadCount;
    private long workingSetBytes;
    
    // ==================== Contadores de CPU (Windows) ====================
    private long cpuCycles = 0;
    private long instructions = 0;
    private double cpuTimePercent = 0.0;
    
    // ==================== Contadores de CPU (Linux) ====================
    private long linuxCpuUser = 0;
    private long linuxCpuSystem = 0;
    
    // ==================== Contadores de Cache ====================
    private long cacheReferences = 0;
    private long cacheMisses = 0;
    
    // ==================== Contadores de Branch ====================
    private long branchInstructions = 0;
    private long branchMisses = 0;
    
    // ==================== Contadores de Sistema ====================
    private long contextSwitches = 0;
    private long pageFaults = 0;
    private long allocatedBytes = 0;
    
    // ==================== Timestamp ====================
    private long timestamp;
    
    // ==================== Deltas (diferenciais) ====================
    private long deltaCycles = 0;
    private long deltaInstructions = 0;
    private double deltaCpuTimePercent = 0.0;
    private long deltaWorkingSetBytes = 0;
    private long deltaLinuxCpuUser = 0;
    private long deltaLinuxCpuSystem = 0;
    private long deltaCacheReferences = 0;
    private long deltaCacheMisses = 0;
    private long deltaBranchInstructions = 0;
    private long deltaBranchMisses = 0;
    private long deltaContextSwitches = 0;
    private long deltaPageFaults = 0;
    private long deltaAllocatedBytes = 0;
    
    // ==================== Getters e Setters ====================
    
    public long getProcessHandle() { return processHandle; }
    public void setProcessHandle(long processHandle) { this.processHandle = processHandle; }
    
    public int getProcessId() { return processId; }
    public void setProcessId(int processId) { this.processId = processId; }
    
    public int getThreadCount() { return threadCount; }
    public void setThreadCount(int threadCount) { this.threadCount = threadCount; }
    
    public long getWorkingSetBytes() { return workingSetBytes; }
    public void setWorkingSetBytes(long workingSetBytes) { this.workingSetBytes = workingSetBytes; }
    
    public long getCpuCycles() { return cpuCycles; }
    public void setCpuCycles(long cpuCycles) { this.cpuCycles = cpuCycles; }
    
    public long getInstructions() { return instructions; }
    public void setInstructions(long instructions) { this.instructions = instructions; }
    
    public double getCpuTimePercent() { return cpuTimePercent; }
    public void setCpuTimePercent(double cpuTimePercent) { this.cpuTimePercent = cpuTimePercent; }
    
    public long getLinuxCpuUser() { return linuxCpuUser; }
    public void setLinuxCpuUser(long linuxCpuUser) { this.linuxCpuUser = linuxCpuUser; }
    
    public long getLinuxCpuSystem() { return linuxCpuSystem; }
    public void setLinuxCpuSystem(long linuxCpuSystem) { this.linuxCpuSystem = linuxCpuSystem; }
    
    public long getCacheReferences() { return cacheReferences; }
    public void setCacheReferences(long cacheReferences) { this.cacheReferences = cacheReferences; }
    
    public long getCacheMisses() { return cacheMisses; }
    public void setCacheMisses(long cacheMisses) { this.cacheMisses = cacheMisses; }
    
    public long getBranchInstructions() { return branchInstructions; }
    public void setBranchInstructions(long branchInstructions) { this.branchInstructions = branchInstructions; }
    
    public long getBranchMisses() { return branchMisses; }
    public void setBranchMisses(long branchMisses) { this.branchMisses = branchMisses; }
    
    public long getContextSwitches() { return contextSwitches; }
    public void setContextSwitches(long contextSwitches) { this.contextSwitches = contextSwitches; }
    
    public long getPageFaults() { return pageFaults; }
    public void setPageFaults(long pageFaults) { this.pageFaults = pageFaults; }
    
    public long getAllocatedBytes() { return allocatedBytes; }
    public void setAllocatedBytes(long allocatedBytes) { this.allocatedBytes = allocatedBytes; }
    
    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
    
    // ==================== Deltas ====================
    
    public long getDeltaCycles() { return deltaCycles; }
    public void setDeltaCycles(long deltaCycles) { this.deltaCycles = deltaCycles; }
    
    public long getDeltaInstructions() { return deltaInstructions; }
    public void setDeltaInstructions(long deltaInstructions) { this.deltaInstructions = deltaInstructions; }
    
    public double getDeltaCpuTimePercent() { return deltaCpuTimePercent; }
    public void setDeltaCpuTimePercent(double deltaCpuTimePercent) { this.deltaCpuTimePercent = deltaCpuTimePercent; }
    
    public long getDeltaWorkingSetBytes() { return deltaWorkingSetBytes; }
    public void setDeltaWorkingSetBytes(long deltaWorkingSetBytes) { this.deltaWorkingSetBytes = deltaWorkingSetBytes; }
    
    public long getDeltaLinuxCpuUser() { return deltaLinuxCpuUser; }
    public void setDeltaLinuxCpuUser(long deltaLinuxCpuUser) { this.deltaLinuxCpuUser = deltaLinuxCpuUser; }
    
    public long getDeltaLinuxCpuSystem() { return deltaLinuxCpuSystem; }
    public void setDeltaLinuxCpuSystem(long deltaLinuxCpuSystem) { this.deltaLinuxCpuSystem = deltaLinuxCpuSystem; }
    
    public long getDeltaCacheReferences() { return deltaCacheReferences; }
    public void setDeltaCacheReferences(long deltaCacheReferences) { this.deltaCacheReferences = deltaCacheReferences; }
    
    public long getDeltaCacheMisses() { return deltaCacheMisses; }
    public void setDeltaCacheMisses(long deltaCacheMisses) { this.deltaCacheMisses = deltaCacheMisses; }
    
    public long getDeltaBranchInstructions() { return deltaBranchInstructions; }
    public void setDeltaBranchInstructions(long deltaBranchInstructions) { this.deltaBranchInstructions = deltaBranchInstructions; }
    
    public long getDeltaBranchMisses() { return deltaBranchMisses; }
    public void setDeltaBranchMisses(long deltaBranchMisses) { this.deltaBranchMisses = deltaBranchMisses; }
    
    public long getDeltaContextSwitches() { return deltaContextSwitches; }
    public void setDeltaContextSwitches(long deltaContextSwitches) { this.deltaContextSwitches = deltaContextSwitches; }
    
    public long getDeltaPageFaults() { return deltaPageFaults; }
    public void setDeltaPageFaults(long deltaPageFaults) { this.deltaPageFaults = deltaPageFaults; }
    
    public long getDeltaAllocatedBytes() { return deltaAllocatedBytes; }
    public void setDeltaAllocatedBytes(long deltaAllocatedBytes) { this.deltaAllocatedBytes = deltaAllocatedBytes; }
    
    // ==================== Métricas Derivadas ====================
    
    /**
     * Taxa de acerto/falta de cache
     * CacheMissRate = (missas / referências) × 100
     */
    public double getCacheMissRate() {
        if (deltaCacheReferences <= 0) {
            return 0.0;
        }
        return (double) deltaCacheMisses / deltaCacheReferences;
    }
    
    /**
     * Taxa de previsão incorreta de branch
     * BranchMispredictionRate = (missas / instruções) × 100
     */
    public double getBranchMispredictionRate() {
        if (deltaBranchInstructions <= 0) {
            return 0.0;
        }
        return (double) deltaBranchMisses / deltaBranchInstructions;
    }
    
    /**
     * Calcula IPC (Instructions Per Cycle) para este snapshot
     */
    private double calculateIPC() {
        if (deltaCycles <= 0) {
            return 0.0;
        }
        return (double) deltaInstructions / deltaCycles;
    }
    
    /**
     * Calcula CPI (Cycles Per Instruction) para este snapshot
     */
    public double calculateCPI() {
        if (deltaInstructions <= 0) {
            return 0.0;
        }
        return (double) deltaCycles / deltaInstructions;
    }
    
    @Override
    public String toString() {
        return String.format(
            "HardwareCountersSnapshot(Cycles=%d, Instructions=%d, IPC=%.3f, CacheMiss=%.2f%%)",
            deltaCycles,
            deltaInstructions,
            calculateIPC(),
            getCacheMissRate() * 100.0
        );
    }
}
