package crossruntimebench.warmup;

import java.util.ArrayList;
import java.util.List;

/**
 * Detector de estabilidade usando Coeficiente de Variação (CV%).
 * 
 * CV% = (desvio padrão / média) * 100
 * 
 * Indicadores:
 * - CV% < 3%: Excelente estabilidade
 * - CV% < 5%: Boa estabilidade (alvo padrão)
 * - CV% < 10%: Estabilidade aceitável
 * - CV% > 10%: Resultado questionável
 * 
 * Implementa IStabilityDetector para consistência com projeto C#.
 */
public class CoefficientOfVariationDetector implements IStabilityDetector {
    
    private final double cvTargetPercent;
    private final int stabilityWindow;
    private final List<Long> measurements;
    private int stableCount;
    
    public CoefficientOfVariationDetector(double cvTargetPercent, int stabilityWindow) {
        this.cvTargetPercent = cvTargetPercent;
        this.stabilityWindow = stabilityWindow;
        this.measurements = new ArrayList<>();
        this.stableCount = 0;
    }
    
    @Override
    public boolean isStable(long measurement) {
        measurements.add(measurement);
        
        // Precisa de pelo menos stabilityWindow medições para verificar
        if (measurements.size() < stabilityWindow) {
            return false;
        }
        
        // Calcula CV% com janela deslizante (últimas stabilityWindow medições)
        double cv = calculateCV();
        
        // Se CV% está mesmo sendo abaixo do alvo, incrementa contador
        if (cv < cvTargetPercent) {
            stableCount++;
        } else {
            stableCount = 0; // Reset se sair de estabilidade
        }
        
        // Retorna true quando atinge stabilityWindow iterações consecutivas estáveis
        return stableCount >= stabilityWindow;
    }
    
    /**
     * Calcula CV% da janela deslizante de medições
     */
    private double calculateCV() {
        if (measurements.size() < stabilityWindow) {
            return Double.MAX_VALUE;
        }
        
        // Pega últimas stabilityWindow medições
        List<Long> window = measurements.subList(
            measurements.size() - stabilityWindow,
            measurements.size()
        );
        
        return calculateCVFromList(window);
    }
    
    /**
     * Calcula CV% de uma lista de medições
     */
    private double calculateCVFromList(List<Long> values) {
        if (values.isEmpty()) {
            return Double.MAX_VALUE;
        }
        
        // Calcula média
        double sum = 0;
        for (long value : values) {
            sum += value;
        }
        double mean = sum / values.size();
        
        // Calcula desvio padrão
        double squaredDiffSum = 0;
        for (long value : values) {
            double diff = value - mean;
            squaredDiffSum += diff * diff;
        }
        double variance = squaredDiffSum / values.size();
        double stdDev = Math.sqrt(variance);
        
        // CV% = (stdDev / mean) * 100
        if (mean == 0) {
            return 0;
        }
        return (stdDev / mean) * 100.0;
    }
    
    @Override
    public double getCurrentCV() {
        if (measurements.isEmpty()) {
            return Double.MAX_VALUE;
        }
        
        List<Long> window = measurements.subList(
            Math.max(0, measurements.size() - stabilityWindow),
            measurements.size()
        );
        
        return calculateCVFromList(window);
    }
    
    @Override
    public double getCurrentMean() {
        if (measurements.isEmpty()) {
            return 0;
        }
        
        double sum = 0;
        for (long measurement : measurements) {
            sum += measurement;
        }
        return sum / measurements.size();
    }
    
    @Override
    public void reset() {
        measurements.clear();
        stableCount = 0;
    }
}
