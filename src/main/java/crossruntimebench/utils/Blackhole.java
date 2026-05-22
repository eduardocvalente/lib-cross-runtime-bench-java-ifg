package crossruntimebench.utils;

/**
 * Blackbox para prevenir Dead Code Elimination (DCE) pelo compilador.
 * 
 * Documentação (Cap 05): Dead Code Elimination
 * ============================================
 * O compilador JIT pode eliminar código cuja saída não é usada.
 * 
 * Problema:
 * ```java
 * public void benchmarkUnsafe() {
 *     int result = 0;
 *     for (int i = 0; i < 1000; i++) {
 *         result += i * i; // Pode ser eliminado!
 *     }
 *     // 'result' nunca é usado = código eliminado
 * }
 * // Resultado: quase 0ns quando deveria levar segundos!
 * ```
 * 
 * Solução: Usar Blackhole.consume() para forçar a execução:
 * ```java
 * public void benchmarkSafe(Blackhole bh) {
 *     int result = 0;
 *     for (int i = 0; i < 1000; i++) {
 *         result += i * i;
 *     }
 *     bh.consume(result); // Código seguro!
 * }
 * ```
 * 
 * Como Funciona:
 * - Usa volatile writes para impedir DCE
 * - Múltiplas atribuições para confundir análise do compilador
 * - Cria dependências de dados que o compilador não consegue eliminar
 */
public class Blackhole {
    
    // Volatile fields para impedir otimizações
    private volatile Object objectSink;
    private volatile int intSink1, intSink2, intSink3;
    private volatile long longSink1, longSink2, longSink3;
    private volatile double doubleSink1, doubleSink2, doubleSink3;
    private volatile boolean booleanSink;
    
    /**
     * Consome um Object, forçando sua execução.
     * Impede que o compilador elimine código que produz este objeto.
     */
    public void consume(Object obj) {
        objectSink = obj; // volatile write impede DCE
    }
    
    /**
     * Consome múltiplos ints para aumentar o custo de eliminação.
     * Múltiplas atribuições confundem análise de escapeamento.
     */
    public void consume(int value) {
        intSink1 = value;
        intSink2 = value;
        intSink3 = value;
    }
    
    /**
     * Consome múltiplos longs.
     */
    public void consume(long value) {
        longSink1 = value;
        longSink2 = value;
        longSink3 = value;
    }
    
    /**
     * Consome múltiplos doubles.
     */
    public void consume(double value) {
        doubleSink1 = value;
        doubleSink2 = value;
        doubleSink3 = value;
    }
    
    /**
     * Consome um boolean.
     */
    public void consume(boolean value) {
        booleanSink = value;
    }
    
    /**
     * Consome um array inteiro.
     * Força a materialização de todo o conteúdo do array.
     */
    public void consume(int[] array) {
        if (array != null) {
            int sum = 0;
            for (int value : array) {
                sum += value;
            }
            consume(sum); // Transitive: consome o resultado
        }
    }
    
    /**
     * Consome um array long.
     */
    public void consume(long[] array) {
        if (array != null) {
            long sum = 0;
            for (long value : array) {
                sum += value;
            }
            consume(sum);
        }
    }
    
    /**
     * Simula uso de CPU através de busy-waiting.
     * Útil para testes de CPU-bound code.
     * 
     * @param tokens Número de "tokens" de CPU (~100ns cada)
     * Exemplo: consumeCPU(1000) ≈ 100μs de CPU
     */
    public void consumeCPU(int tokens) {
        long endTime = System.nanoTime() + tokens * 100L;
        while (System.nanoTime() < endTime) {
            // Spin-loop: CPU vazio mas queima ciclos
            // onSpinWait() dá dica ao CPU para entrar em estado low-power
            Thread.onSpinWait();
        }
    }
    
    /**
     * Adiciona uma dependência artificial entre computações.
     * Impede que o compilador reordene ou elimine código.
     * 
     * Exemplo:
     * ```java
     * long value = expensiveComputation();
     * blackhole.addDependency(value);
     * ```
     */
    public long addDependency(long value) {
        // Retorna value com uma dependência de volatile read
        // Garante que o valor anterior não pode ser eliminado
        return value + longSink1 - longSink1;
    }
    
    /**
     * Retorna um dummy para preencher valor de retorno vazio.
     * Útil quando benchmark retorna void mas precisa criar dependency.
     */
    public int getDummy() {
        return intSink1 + intSink2 + intSink3;
    }
    
    /**
     * Força sincronização de memória sem operações reais de I/O.
     * Útil para criar barriers de memória.
     */
    public void createMemoryBarrier() {
        synchronized (this) {
            // Implicit memory barrier
        }
    }
}
