package crossruntimebench.metrics;

import java.util.Map;

/**
 * Classe que representa as métricas padronizadas coletadas pela biblioteca.
 * Mantém o contrato oficial estabelecido para garantir consistência
 * entre diferentes linguagens e ecossistemas.
 */
public class StandardMetrics {
    
    private final Map<String, Object> rawMetrics;
    
    public StandardMetrics(Map<String, Object> rawMetrics) {
        this.rawMetrics = rawMetrics;
    }
    
    /**
     * @return Todas as métricas brutas coletadas
     */
    public Map<String, Object> getRawMetrics() {
        return rawMetrics;
    }
    
    /**
     * @return Métricas de tempo (timing)
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getTiming() {
        return (Map<String, Object>) rawMetrics.get("timing");
    }
    
    /**
     * @return Métricas de CPU
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getCpu() {
        return (Map<String, Object>) rawMetrics.get("cpu");
    }
    
    /**
     * @return Métricas de memória
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getMemory() {
        return (Map<String, Object>) rawMetrics.get("memory");
    }
    
    /**
     * @return Métricas de garbage collection
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getGarbageCollection() {
        return (Map<String, Object>) rawMetrics.get("gc");
    }
    
    /**
     * @return Métricas de throughput
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getThroughput() {
        return (Map<String, Object>) rawMetrics.get("throughput");
    }
    
    /**
     * @return Métricas do sistema
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getSystem() {
        return (Map<String, Object>) rawMetrics.get("system");
    }
    
    /**
     * Obtém uma métrica específica por caminho.
     * 
     * @param path Caminho da métrica (ex: "timing.wall_time_ms", "cpu.cpu_usage_percent")
     * @return Valor da métrica ou null se não encontrada
     */
    public Object getMetric(String path) {
        String[] parts = path.split("\\.");
        Object current = rawMetrics;
        
        for (String part : parts) {
            if (current instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = (Map<String, Object>) current;
                current = map.get(part);
            } else {
                return null;
            }
        }
        
        return current;
    }
    
    /**
     * @return Tempo de parede (wall time) em milissegundos
     */
    public Double getWallTimeMs() {
        String value = (String) getMetric("timing.wall_time_ms");
        if (value != null) {
            // Remove vírgulas que podem aparecer na formatação de números
            return Double.parseDouble(value.replace(",", "."));
        }
        return null;
    }
    
    /**
     * @return Uso de CPU em porcentagem
     */
    public Double getCpuUsagePercent() {
        String value = (String) getMetric("cpu.cpu_usage_percent");
        if (value != null) {
            // Remove vírgulas que podem aparecer na formatação de números
            return Double.parseDouble(value.replace(",", "."));
        }
        return null;
    }
    
    /**
     * @return Bytes de memória heap utilizados
     */
    public Long getHeapUsedBytes() {
        return (Long) getMetric("memory.heap_used_bytes");
    }
    
    /**
     * @return Número total de coletas de garbage collection
     */
    public Long getTotalGcCollections() {
        return (Long) getMetric("gc.total_collections");
    }
    
    /**
     * @return Operações por segundo
     */
    public Long getOperationsPerSec() {
        return (Long) getMetric("throughput.operations_per_sec");
    }
    
    /**
     * Converte as métricas para string formatada
     * @return Representação textual das métricas principais
     */
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== Standard Metrics Summary ===\n");
        
        Double wallTime = getWallTimeMs();
        if (wallTime != null) {
            sb.append(String.format("Wall Time: %.2f ms\n", wallTime));
        }
        
        Double cpuUsage = getCpuUsagePercent();
        if (cpuUsage != null) {
            sb.append(String.format("CPU Usage: %.2f%%\n", cpuUsage));
        }
        
        Long heapUsed = getHeapUsedBytes();
        if (heapUsed != null) {
            sb.append(String.format("Heap Used: %,d bytes\n", heapUsed));
        }
        
        Long gcCollections = getTotalGcCollections();
        if (gcCollections != null) {
            sb.append(String.format("GC Collections: %d\n", gcCollections));
        }
        
        Long operationsPerSec = getOperationsPerSec();
        if (operationsPerSec != null) {
            sb.append(String.format("Operations/sec: %,d\n", operationsPerSec));
        }
        
        return sb.toString().trim();
    }
}