package crossruntimebench.statistics;

/**
 * Intervalo de Confiança de 95%.
 * 
 * INTERPRETAÇÃO:
 * Se você rodar o benchmark 100 vezes (com 100 datasets diferentes),
 * ~95 dessas vezes a verdadeira média estará dentro deste intervalo.
 * 
 * WIDTH (largura) do intervalo indica confiança:
 * - IC estreita (&lt; 2% da média) = estimativa muito confiável
 * - IC larga (&gt; 10% da média) = estimativa imprecisa (mais amostras?)
 * 
 * Equivalente ao ConfidenceInterval record em C#.
 */
public class ConfidenceInterval {
    private final double lower;
    private final double upper;

    public ConfidenceInterval(double lower, double upper) {
        this.lower = lower;
        this.upper = upper;
    }

    public double getLower() { return lower; }
    public double getUpper() { return upper; }
    
    /**
     * Retorna a largura do intervalo (upper - lower).
     */
    public double getWidth() {
        return upper - lower;
    }
    
    /**
     * Retorna o ponto médio do intervalo.
     */
    public double getMidpoint() {
        return (lower + upper) / 2.0;
    }

    @Override
    public String toString() {
        return String.format("[%.2f, %.2f]", lower, upper);
    }
    
    /**
     * Retorna o intervalo formatado em milissegundos.
     */
    public String toStringMs() {
        return String.format("[%.3f, %.3f] ms", lower / 1_000_000.0, upper / 1_000_000.0);
    }
}
