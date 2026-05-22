package crossruntimebench.metrics;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.GarbageCollectorMXBean;
import java.util.List;

/**
 * Coleta métricas de memória e estatísticas de GC.
 * 
 * Fornece informações sobre:
 * - Uso de heap (usado, comprometido, máximo)
 * - Uso de non-heap
 * - Estatísticas de GC (coletas por geração)
 */
public class MemoryMetricsCollector {
    private final MemoryMXBean memoryBean;
    private final List<GarbageCollectorMXBean> gcBeans;
    private final long[] lastGcCounts;

    public MemoryMetricsCollector() {
        this.memoryBean = ManagementFactory.getMemoryMXBean();
        this.gcBeans = ManagementFactory.getGarbageCollectorMXBeans();
        this.lastGcCounts = new long[3]; // Gen 0, 1, 2
        
        // Inicializar contadores de GC
        updateGcCounts();
    }

    /**
     * Coleta métricas de memória atual.
     * 
     * @return MemoryMetrics com informações de heap, non-heap e GC
     */
    public MemoryMetrics collect() {
        MemoryUsage heapUsage = memoryBean.getHeapMemoryUsage();
        MemoryUsage nonHeapUsage = memoryBean.getNonHeapMemoryUsage();
        
        MemoryMetrics metrics = new MemoryMetrics();
        metrics.setHeapUsed(heapUsage.getUsed());
        metrics.setHeapCommitted(heapUsage.getCommitted());
        metrics.setHeapMax(heapUsage.getMax());
        metrics.setNonHeapUsed(nonHeapUsage.getUsed());
        metrics.setNonHeapCommitted(nonHeapUsage.getCommitted());
        
        // Coletar estatísticas de GC
        updateGcStats(metrics);
        
        return metrics;
    }

    /**
     * Obtém uso total de heap em bytes.
     */
    public long getHeapUsed() {
        return memoryBean.getHeapMemoryUsage().getUsed();
    }

    /**
     * Obtém máximo de heap disponível em bytes.
     */
    public long getHeapMax() {
        return memoryBean.getHeapMemoryUsage().getMax();
    }

    /**
     * Obtém uso de non-heap em bytes.
     */
    public long getNonHeapUsed() {
        return memoryBean.getNonHeapMemoryUsage().getUsed();
    }

    /**
     * Atualiza baseline de contadores de GC para o momento atual.
     * Deve ser chamado imediatamente antes do loop de medição (após warmup e forceGc)
     * para que os deltas capturem apenas coletas durante o benchmark.
     */
    public void resetBaseline() {
        updateGcCounts();
    }

    /**
     * Força coleta de lixo (sugestão ao GC).
     */
    public void forceGc() {
        System.gc();
    }

    private void updateGcCounts() {
        // FIX J-1: Classificar por nome (não por índice) — mesma lógica de
        // BenchmarkRunner.getGcCounts() para garantir mapeamento estável entre JVMs.
        long[] classified = getClassifiedGcCounts();
        lastGcCounts[0] = classified[0];
        lastGcCounts[1] = classified[1];
        lastGcCounts[2] = classified[2];
    }

    private long[] getClassifiedGcCounts() {
        long young = 0, old = 0, intermediate = 0;
        for (GarbageCollectorMXBean bean : gcBeans) {
            String name = bean.getName().toLowerCase();
            long count = Math.max(0, bean.getCollectionCount());
            if (isYoungGenerationCollector(name)) young += count;
            else if (isOldGenerationCollector(name)) old += count;
            else intermediate += count;
        }
        return new long[]{ young, old, intermediate };
    }

    private static boolean isYoungGenerationCollector(String name) {
        return name.contains("young") || name.contains("minor") || name.contains("parnew")
            || name.contains("copy") || name.contains("ps scavenge")
            || name.contains("z young")           // ZGC: "Z Young Generation"
            || name.contains("shenandoah cycles"); // Shenandoah: concurrent young
    }

    private static boolean isOldGenerationCollector(String name) {
        return name.contains("old") || name.contains("major") || name.contains("cms")
            || name.contains("marksweep") || name.contains("ps marksweep")
            || name.contains("tenured") || name.contains("concurrent mark")
            || name.equals("zgc")                  // ZGC legacy (single-gen)
            || name.contains("z old")              // ZGC: "Z Old Generation"
            || name.contains("shenandoah pauses"); // Shenandoah: STW pauses (old)
    }

    private void updateGcStats(MemoryMetrics metrics) {
        // FIX J-1: Delta em vez de absoluto, classificado por nome em vez de índice.
        long[] current = getClassifiedGcCounts();
        metrics.setGen0Collections((int)Math.max(0, current[0] - lastGcCounts[0]));
        metrics.setGen1Collections((int)Math.max(0, current[1] - lastGcCounts[1]));
        metrics.setGen2Collections((int)Math.max(0, current[2] - lastGcCounts[2]));
    }

    /**
     * Classe interna para armazenar métricas de memória.
     */
    public static class MemoryMetrics {
        private long heapUsed;
        private long heapCommitted;
        private long heapMax;
        private long nonHeapUsed;
        private long nonHeapCommitted;
        private int gen0Collections;
        private int gen1Collections;
        private int gen2Collections;

        // Getters e Setters
        public long getHeapUsed() { return heapUsed; }
        public void setHeapUsed(long heapUsed) { this.heapUsed = heapUsed; }

        public long getHeapCommitted() { return heapCommitted; }
        public void setHeapCommitted(long heapCommitted) { this.heapCommitted = heapCommitted; }

        public long getHeapMax() { return heapMax; }
        public void setHeapMax(long heapMax) { this.heapMax = heapMax; }

        public long getNonHeapUsed() { return nonHeapUsed; }
        public void setNonHeapUsed(long nonHeapUsed) { this.nonHeapUsed = nonHeapUsed; }

        public long getNonHeapCommitted() { return nonHeapCommitted; }
        public void setNonHeapCommitted(long nonHeapCommitted) { this.nonHeapCommitted = nonHeapCommitted; }

        public int getGen0Collections() { return gen0Collections; }
        public void setGen0Collections(int gen0Collections) { this.gen0Collections = gen0Collections; }

        public int getGen1Collections() { return gen1Collections; }
        public void setGen1Collections(int gen1Collections) { this.gen1Collections = gen1Collections; }

        public int getGen2Collections() { return gen2Collections; }
        public void setGen2Collections(int gen2Collections) { this.gen2Collections = gen2Collections; }

        public long getTotalHeap() { return heapUsed + nonHeapUsed; }
    }
}
