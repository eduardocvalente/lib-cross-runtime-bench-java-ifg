package crossruntimebench.statistics;

/**
 * Métodos de testes estatísticos de significância.
 * 
 * Equivalente ao StatisticalTestMethod enum em C#.
 */
public enum StatisticalTestMethod {
    /**
     * Teste t de Welch para amostras independentes.
     * Não assume variâncias iguais (mais robusto que t-test padrão).
     */
    WELCH_T_TEST("Welch t-test"),
    
    /**
     * Teste de Mann-Whitney U (não-paramétrico).
     * Para dados que não seguem distribuição normal.
     */
    MANN_WHITNEY_U("Mann-Whitney U"),
    
    /**
     * Teste t pareado para amostras dependentes.
     * Usado quando as mesmas unidades são medidas duas vezes.
     */
    PAIRED_T_TEST("Paired t-test");

    private final String description;

    StatisticalTestMethod(String description) {
        this.description = description;
    }

    public String getDescription() { return description; }

    @Override
    public String toString() {
        return description;
    }
}
