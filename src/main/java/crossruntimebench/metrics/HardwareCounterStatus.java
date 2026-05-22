package crossruntimebench.metrics;

import java.util.EnumSet;
import java.util.Set;

/**
 * Status de disponibilidade dos contadores de hardware.
 * Implementa flags bitmask similar ao enum C# com [Flags].
 * 
 * Usado para indicar quais contadores estão disponíveis
 * na plataforma atual e com as permissões atuais.
 */
public enum HardwareCounterStatus {
    NONE(0),
    CPU_TIME_AVAILABLE(1),
    CPU_CYCLES_AVAILABLE(2),
    INSTRUCTIONS_AVAILABLE(4),
    MEMORY_METRICS_AVAILABLE(8),
    CACHE_METRICS_AVAILABLE(16),
    BRANCH_METRICS_AVAILABLE(32),
    CONTEXT_SWITCHES_AVAILABLE(64),
    PAGE_FAULTS_AVAILABLE(128);
    
    private final int value;
    
    HardwareCounterStatus(int value) {
        this.value = value;
    }
    
    public int getValue() {
        return value;
    }
    
    /**
     * Converte um conjunto de flags para um valor inteiro bitmask.
     */
    public static int toInt(Set<HardwareCounterStatus> flags) {
        int result = 0;
        for (HardwareCounterStatus flag : flags) {
            result |= flag.value;
        }
        return result;
    }
    
    /**
     * Converte um valor inteiro bitmask para um conjunto de flags.
     */
    public static Set<HardwareCounterStatus> fromInt(int value) {
        Set<HardwareCounterStatus> result = EnumSet.noneOf(HardwareCounterStatus.class);
        for (HardwareCounterStatus flag : values()) {
            if (flag != NONE && (value & flag.value) != 0) {
                result.add(flag);
            }
        }
        if (result.isEmpty()) {
            result.add(NONE);
        }
        return result;
    }
    
    /**
     * Verifica se um valor bitmask contém uma flag específica.
     */
    public static boolean hasFlag(int value, HardwareCounterStatus flag) {
        return (value & flag.value) != 0;
    }
    
    /**
     * Cria um conjunto com todas as métricas disponíveis.
     */
    public static Set<HardwareCounterStatus> allAvailable() {
        return EnumSet.of(
            CPU_TIME_AVAILABLE,
            CPU_CYCLES_AVAILABLE,
            INSTRUCTIONS_AVAILABLE,
            MEMORY_METRICS_AVAILABLE,
            CACHE_METRICS_AVAILABLE,
            BRANCH_METRICS_AVAILABLE,
            CONTEXT_SWITCHES_AVAILABLE,
            PAGE_FAULTS_AVAILABLE
        );
    }
    
    /**
     * Valor inteiro para todas as métricas disponíveis.
     */
    public static int ALL_AVAILABLE_VALUE = 
        CPU_TIME_AVAILABLE.value | 
        CPU_CYCLES_AVAILABLE.value | 
        INSTRUCTIONS_AVAILABLE.value | 
        MEMORY_METRICS_AVAILABLE.value |
        CACHE_METRICS_AVAILABLE.value |
        BRANCH_METRICS_AVAILABLE.value |
        CONTEXT_SWITCHES_AVAILABLE.value |
        PAGE_FAULTS_AVAILABLE.value;
}
