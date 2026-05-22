package crossruntimebench.reporters;

import crossruntimebench.models.BenchmarkResult;

/**
 * Interface para reporters que exportam resultados em vários formatos.
 * 
 * Permite múltiplos formatos de saída (JSON, Console, HTML, etc).
 * 
 * Equivalente ao IReporter.cs do projeto C#.
 */
public interface IReporter {
    
    /**
     * Exporta resultado de benchmark.
     * 
     * @param result BenchmarkResult a ser exportado
     */
    void report(BenchmarkResult result);
    
    /**
     * Retorna nome do reporter.
     * 
     * @return Nome identificador do reporter
     */
    String getName();
}
