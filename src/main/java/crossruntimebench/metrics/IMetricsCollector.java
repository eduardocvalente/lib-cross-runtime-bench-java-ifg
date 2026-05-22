package crossruntimebench.metrics;

import java.util.Map;

/**
 * Interface base para coletores de métricas.
 * Permite extensibilidade do sistema de coleta de métricas.
 * 
 * Equivalente ao IMetricsCollector.cs do projeto C#.
 */
public interface IMetricsCollector {
    
    /**
     * Coleta métricas e retorna como dicionário.
     * 
     * @return Map com nome → valor das métricas coletadas
     */
    Map<String, Object> collect();
    
    /**
     * Nome do coletor de métricas.
     * 
     * @return Nome identificador do coletor
     */
    String getName();
    
    /**
     * Indica se o coletor está disponível na plataforma atual.
     * 
     * @return true se o coletor pode ser usado, false caso contrário
     */
    boolean isAvailable();
}
