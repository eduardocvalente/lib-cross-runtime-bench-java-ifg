package crossruntimebench.warmup;

/**
 * Interface para detectores de estabilidade de performance.
 * 
 * Um detector determina quando o sistema alcançou estabilidade
 * e é seguro parar o warmup e começar o benchmark real.
 * 
 * Permite diferentes estratégias de detecção (CV%, convergência, etc).
 * 
 * Equivalente ao IStabilityDetector.cs do projeto C#.
 */
public interface IStabilityDetector {
    
    /**
     * Adiciona uma medição e verifica se o sistema está estável.
     * 
     * @param measurement Tempo de execução em nanosegundos
     * @return true se o sistema atingiu estabilidade
     */
    boolean isStable(long measurement);
    
    /**
     * Obtém o CV% atual calculado.
     * 
     * @return Coeficiente de Variação atual (%)
     */
    double getCurrentCV();
    
    /**
     * Obtém a média atual das medições.
     * 
     * @return Média em nanosegundos
     */
    double getCurrentMean();
    
    /**
     * Reseta o estado do detector.
     */
    void reset();
}
