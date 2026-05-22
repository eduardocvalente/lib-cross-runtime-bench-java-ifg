package crossruntimebench;

import crossruntimebench.examples.SimpleExample;
import crossruntimebench.examples.AlgorithmComparisonExample;

/**
 * Entrada principal da biblioteca Cross Runtime Benchmark - Java Advanced Edition.
 * 
 * Executa exemplos de demonstração.
 */
public class Main {
    
    public static void main(String[] args) {
        System.out.println("========================================");
        System.out.println("  Cross Runtime Benchmark Library - Java");
        System.out.println("  Advanced Edition - February 2026");
        System.out.println("========================================\n");

        try {
            // Executar exemplos simples
            SimpleExample.main(new String[]{});
            
            // Executar exemplo de comparação de algoritmos
            System.out.println("\n\n");
            AlgorithmComparisonExample.main(new String[]{});
            
            System.out.println("\n\n========================================");
            System.out.println("  ✅ Todos os exemplos concluídos com sucesso!");
            System.out.println("========================================\n");
            
        } catch (Exception ex) {
            System.err.println("❌ Erro durante execução: " + ex.getMessage());
            ex.printStackTrace();
            System.exit(1);
        }
    }
}