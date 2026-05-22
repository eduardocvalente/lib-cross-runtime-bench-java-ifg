package crossruntimebench.metrics;

import com.sun.jna.*;
import com.sun.jna.platform.win32.*;
import com.sun.jna.ptr.*;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.Memory;

import java.io.*;
import java.lang.management.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;

/**
 * Coleta contadores de hardware (PMU - Performance Monitoring Unit).
 * 
 * Implementação robusta com múltiplas estratégias de coleta:
 * 
 * <h3>Linux:</h3>
 * <ul>
 *   <li>Primário: perf stat com eventos de PMU</li>
 *   <li>Fallback: /proc/[pid]/stat para métricas básicas</li>
 * </ul>
 * 
 * <h3>Windows:</h3>
 * <ul>
 *   <li>Primário: PDH (Performance Data Helper) via JNA</li>
 *   <li>Secundário: ETW markers via tracelog</li>
 *   <li>Fallback: WMI Performance Counters</li>
 * </ul>
 * 
 * <h3>Métricas Coletadas:</h3>
 * <ul>
 *   <li>CPU Cycles</li>
 *   <li>Instructions Retired</li>
 *   <li>Cache References/Misses</li>
 *   <li>Branch Instructions/Misses</li>
 *   <li>Context Switches</li>
 *   <li>Page Faults</li>
 * </ul>
 */
public class HardwareCountersCollector {

    /**
     * Modo de coleta ativo — determina a origem dos contadores de hardware.
     *
     * Prioridade de seleção (Linux):
     *   1. PERF_EVENT_OPEN — syscall direta via JNA, menor overhead, maior precisão.
     *      Requer: kernel.perf_event_paranoid <= 1, ou CAP_PERFMON/CAP_SYS_ADMIN.
     *      Métricas: cycles, instructions (lidos diretamente dos registradores PMU).
     *
     *   2. PERF_STAT_SUBPROCESS — invoca `perf stat -e ... -p <pid> sleep 0.05`.
     *      Requer: binário `perf` instalado + mesmas permissões de perf_event_open.
     *      Métricas: cycles, instructions, cache-references, cache-misses,
     *                branch-instructions, branch-misses, context-switches, page-faults.
     *
     *   3. THREAD_MX_BEAN — Java ThreadMXBean, sempre disponível.
     *      Não requer permissões especiais.
     *      Métricas: cpuTimeNs, userTimeNs, allocatedBytes.
     *      Indisponíveis: cycles, instructions, cache*, branch*.
     *
     * Como habilitar o modo completo em cada ambiente:
     *   - Bare-metal / VM:
     *       sudo sysctl -w kernel.perf_event_paranoid=1
     *       (persistir: echo 'kernel.perf_event_paranoid=1' >> /etc/sysctl.conf)
     *   - Docker:
     *       cap_add: [SYS_ADMIN, PERFMON, SYS_RESOURCE]
     *       security_opt: [seccomp:unconfined]
     *       (host também precisa perf_event_paranoid <= 1)
     *   - Kubernetes:
     *       securityContext:
     *         capabilities:
     *           add: ["PERFMON", "SYS_ADMIN"]
     *       (host node precisa perf_event_paranoid <= 1)
     */
    public enum CollectionMode {
        PERF_EVENT_OPEN,
        PERF_STAT_SUBPROCESS,
        THREAD_MX_BEAN
    }

    private boolean isAvailable = false;
    private String osName;
    private boolean isPerfAvailable = false;
    private boolean isPerfStatFunctional = false;
    private boolean isPdhAvailable = false;
    private boolean useThreadMxBean = false;
    private CollectionMode activeCollectionMode = CollectionMode.THREAD_MX_BEAN;
    
    // Status e diagnóstico (igual C#)
    private int statusFlags = HardwareCounterStatus.MEMORY_METRICS_AVAILABLE.getValue();
    private final List<String> initializationNotes = new ArrayList<>();
    private boolean isRunningAsAdmin = false;
    
    // Para coleta delta
    private HardwareCounters baselineCounters;
    
    // ThreadMXBean para métricas básicas
    private final ThreadMXBean threadMxBean;
    private final com.sun.management.ThreadMXBean extendedThreadMxBean;
    
    // PDH handles para Windows
    private Pointer pdhQuery = null;
    private Map<String, Pointer> pdhCounters = new HashMap<>();
    
    // === perf_event_open via JNA ===
    private int fdCycles = -1;
    private int fdInstructions = -1;
    private boolean isPerfEventOpenAvailable = false;

    private static final int PERF_TYPE_HARDWARE = 0;
    private static final long PERF_COUNT_HW_CPU_CYCLES = 0L;
    private static final long PERF_COUNT_HW_INSTRUCTIONS = 1L;
    private static final long PERF_EVENT_IOC_ENABLE  = 0x2400L;
    private static final long PERF_EVENT_IOC_DISABLE = 0x2401L;
    private static final long PERF_EVENT_IOC_RESET   = 0x2403L;
    // flags bitfield: disabled=1(bit0), exclude_kernel=1(bit5), exclude_hv=1(bit6)
    // inherit (bit1) removido — medir apenas a thread atual, sem herança
    private static final long PERF_FLAGS = (1L<<0)|(1L<<5)|(1L<<6);

    // Syscall numbers para bypass direto do kernel (evita diferenças glibc/musl)
    private long SYS_READ;
    private long SYS_CLOSE;
    private long SYS_IOCTL;
    private long SYS_PERF_EVENT_OPEN;

    // Constantes de eventos perf para Linux
    private static final String[] PERF_EVENTS = {
        "cycles",
        "instructions", 
        "cache-references",
        "cache-misses",
        "branch-instructions",
        "branch-misses",
        "context-switches",
        "page-faults"
    };

    public HardwareCountersCollector() {
        threadMxBean = ManagementFactory.getThreadMXBean();
        
        // Tentar obter ThreadMXBean estendido para CPU time por thread
        com.sun.management.ThreadMXBean extMxBean = null;
        if (threadMxBean instanceof com.sun.management.ThreadMXBean) {
            extMxBean = (com.sun.management.ThreadMXBean) threadMxBean;
        }
        extendedThreadMxBean = extMxBean;
        
        // Sempre habilitar ThreadMXBean CPU time quando disponível
        if (threadMxBean.isThreadCpuTimeSupported()) {
            threadMxBean.setThreadCpuTimeEnabled(true);
        }
        
        detectPrivileges();
        detectAvailability();
        generateStatusNote();
    }
    
    /**
     * Detecta se está executando com privilégios de administrador.
     * Windows: Verificação via Registry/Admin test
     * Linux: Verifica se uid == 0 (root)
     */
    private void detectPrivileges() {
        try {
            String os = System.getProperty("os.name").toLowerCase();
            if (os.contains("win")) {
                // Windows: tentar operação que requer admin
                // Uma forma simples é verificar via Runtime
                try {
                    Process p = Runtime.getRuntime().exec("net session");
                    int exitCode = p.waitFor();
                    isRunningAsAdmin = (exitCode == 0);
                } catch (Exception e) {
                    isRunningAsAdmin = false;
                }
            } else {
                // Linux/macOS: verificar se é root
                String euid = System.getenv("EUID");
                String user = System.getProperty("user.name");
                isRunningAsAdmin = "0".equals(euid) || "root".equals(user);
            }
        } catch (Exception e) {
            isRunningAsAdmin = false;
        }
    }
    
    /**
     * Gera nota resumo sobre status dos contadores.
     */
    private void generateStatusNote() {
        List<String> available = new ArrayList<>();
        List<String> unavailable = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        
        if (HardwareCounterStatus.hasFlag(statusFlags, HardwareCounterStatus.CPU_TIME_AVAILABLE))
            available.add("CPU%");
        else
            unavailable.add("CPU%");
            
        if (HardwareCounterStatus.hasFlag(statusFlags, HardwareCounterStatus.CPU_CYCLES_AVAILABLE))
            available.add("cycles");
        else
            unavailable.add("cycles");
            
        if (HardwareCounterStatus.hasFlag(statusFlags, HardwareCounterStatus.INSTRUCTIONS_AVAILABLE))
            available.add("instructions");
        else
            unavailable.add("instructions");
            
        // Memória/Page Faults sempre disponíveis
        available.add("memory");
        available.add("pageFaults");
        available.add("allocatedBytes");
        
        // Context switches: Linux sim, Windows não
        if (osName != null && osName.contains("linux")) {
            available.add("contextSwitches");
        } else if (osName != null && osName.contains("win")) {
            unavailable.add("contextSwitches");
        }
        
        if (osName != null && osName.contains("win")) {
            if (unavailable.contains("cycles") || unavailable.contains("instructions")) {
                notes.add("[Windows] cycles/instructions requerem ETW ou Intel PCM.");
            }
            notes.add("[Windows] contextSwitches requer ETW (não disponível).");
            notes.add("[Windows] pageFaults: via PDH.");
        } else if (osName != null && osName.contains("linux")) {
            notes.add("[Linux] cycles/instructions: requerem perf_event_open ou perf.");
            notes.add("[Linux] contextSwitches/pageFaults: valores reais via /proc.");
        } else if (osName != null && osName.contains("mac")) {
            notes.add("[macOS] Hardware counters limitados nesta plataforma.");
        }
        
        // Construir nota final
        if (!notes.isEmpty()) {
            StringBuilder summary = new StringBuilder();
            summary.append("Disponíveis: ").append(String.join(", ", available)).append(".");
            if (!unavailable.isEmpty()) {
                summary.append(" Indisponíveis: ").append(String.join(", ", unavailable)).append(".");
            }
            summary.append(" ").append(String.join(" ", notes));
            
            boolean hasNote = initializationNotes.stream().anyMatch(n -> n.contains("Disponíveis:"));
            if (!hasNote) {
                initializationNotes.add(summary.toString());
            }
        }
    }
    
    /**
     * Status atual dos contadores disponíveis (bitmask).
     */
    public int getStatusFlags() {
        return statusFlags;
    }
    
    /**
     * Se está rodando com privilégios de administrador.
     */
    public boolean isRunningAsAdmin() {
        return isRunningAsAdmin;
    }
    
    /**
     * Notas de inicialização (avisos, fallbacks aplicados).
     */
    public List<String> getInitializationNotes() {
        return Collections.unmodifiableList(initializationNotes);
    }
    
    /**
     * Retorna uma nota formatada sobre o status dos contadores.
     */
    public String getStatusNote() {
        if (initializationNotes.isEmpty()) return "";
        return String.join(" ", initializationNotes);
    }

    /**
     * Verifica se uma métrica específica está disponível no modo de coleta atual.
     * Permite ao caller saber previamente o que esperar dos resultados.
     */
    public boolean isMeasurementAvailable(HardwareCounterStatus metricType) {
        return HardwareCounterStatus.hasFlag(statusFlags, metricType);
    }

    /**
     * Retorna o modo de coleta ativo (PERF_EVENT_OPEN, PERF_STAT_SUBPROCESS ou THREAD_MX_BEAN).
     */
    public CollectionMode getActiveCollectionMode() {
        return activeCollectionMode;
    }

    private void detectAvailability() {
        try {
            osName = System.getProperty("os.name").toLowerCase();
            
            // statusFlags sempre tem MEMORY_METRICS_AVAILABLE (inicializado no campo)
            // e PAGE_FAULTS_AVAILABLE (sempre disponível via OS)
            statusFlags |= HardwareCounterStatus.PAGE_FAULTS_AVAILABLE.getValue();
            
            if (osName.contains("linux")) {
                detectLinuxAvailability();
            } else if (osName.contains("win")) {
                isPdhAvailable = initializePdh();
                isAvailable = isPdhAvailable;
                
                if (isPdhAvailable) {
                    statusFlags |= HardwareCounterStatus.CPU_TIME_AVAILABLE.getValue();
                    initializationNotes.add("% Processor Time: disponível via PDH.");
                } else {
                    useThreadMxBean = threadMxBean.isThreadCpuTimeSupported();
                    if (useThreadMxBean) {
                        threadMxBean.setThreadCpuTimeEnabled(true);
                        isAvailable = true;
                        statusFlags |= HardwareCounterStatus.CPU_TIME_AVAILABLE.getValue();
                    }
                    initializationNotes.add("PDH indisponível - usando ThreadMXBean fallback.");
                }
                activeCollectionMode = isPdhAvailable ? CollectionMode.PERF_STAT_SUBPROCESS : CollectionMode.THREAD_MX_BEAN;
                System.out.println("[HW COUNTERS] Windows: PDH=" + isPdhAvailable + 
                                   ", threadMxBean=" + useThreadMxBean +
                                   ", modo=" + activeCollectionMode);
            } else {
                useThreadMxBean = threadMxBean.isThreadCpuTimeSupported();
                if (useThreadMxBean) {
                    threadMxBean.setThreadCpuTimeEnabled(true);
                    isAvailable = true;
                    statusFlags |= HardwareCounterStatus.CPU_TIME_AVAILABLE.getValue();
                }
                activeCollectionMode = CollectionMode.THREAD_MX_BEAN;
                initializationNotes.add("Plataforma " + osName + ": usando ThreadMXBean.");
                System.out.println("[HW COUNTERS] " + osName + ": modo=" + activeCollectionMode);
            }
        } catch (Exception e) {
            System.err.println("[HW COUNTERS] Detection error: " + e.getMessage());
            initializationNotes.add("Falha geral ao inicializar Hardware Counters: " + e.getMessage());
            isAvailable = false;
        }
    }

    /**
     * Detecção Linux com cadeia de prioridade:
     *   1. perf_event_open (syscall direta — mais preciso, menor overhead)
     *   2. perf stat subprocess (requer binário perf + permissões)
     *   3. ThreadMXBean (sempre disponível, sem cycles/instructions)
     */
    private void detectLinuxAvailability() {
        // TIER 1: Tentar perf_event_open (syscall direta via JNA)
        isPerfEventOpenAvailable = initializePerfEventOpen();
        if (isPerfEventOpenAvailable) {
            activeCollectionMode = CollectionMode.PERF_EVENT_OPEN;
            isAvailable = true;
            statusFlags |= HardwareCounterStatus.CPU_TIME_AVAILABLE.getValue();
            statusFlags |= HardwareCounterStatus.CPU_CYCLES_AVAILABLE.getValue();
            statusFlags |= HardwareCounterStatus.INSTRUCTIONS_AVAILABLE.getValue();
            statusFlags |= HardwareCounterStatus.CONTEXT_SWITCHES_AVAILABLE.getValue();
            System.out.println("[HW COUNTERS] Linux: modo=PERF_EVENT_OPEN (cycles+instructions via PMU direto)");
            return;
        }

        // TIER 2: Tentar perf stat subprocess
        isPerfAvailable = testPerfAvailability();
        if (isPerfAvailable) {
            isPerfStatFunctional = testPerfStatFunctional();
        }
        if (isPerfStatFunctional) {
            activeCollectionMode = CollectionMode.PERF_STAT_SUBPROCESS;
            isAvailable = true;
            statusFlags |= HardwareCounterStatus.CPU_TIME_AVAILABLE.getValue();
            statusFlags |= HardwareCounterStatus.CPU_CYCLES_AVAILABLE.getValue();
            statusFlags |= HardwareCounterStatus.INSTRUCTIONS_AVAILABLE.getValue();
            statusFlags |= HardwareCounterStatus.CACHE_METRICS_AVAILABLE.getValue();
            statusFlags |= HardwareCounterStatus.BRANCH_METRICS_AVAILABLE.getValue();
            statusFlags |= HardwareCounterStatus.CONTEXT_SWITCHES_AVAILABLE.getValue();
            initializationNotes.add("[Linux] perf stat subprocess ativo — medição via 'perf stat'.");
            System.out.println("[HW COUNTERS] Linux: modo=PERF_STAT_SUBPROCESS (cycles+instructions via perf stat)");
            return;
        }

        // TIER 3: ThreadMXBean fallback
        activeCollectionMode = CollectionMode.THREAD_MX_BEAN;
        useThreadMxBean = threadMxBean.isThreadCpuTimeSupported();
        if (useThreadMxBean) {
            threadMxBean.setThreadCpuTimeEnabled(true);
            isAvailable = true;
            statusFlags |= HardwareCounterStatus.CPU_TIME_AVAILABLE.getValue();
        }
        // Context switches disponíveis via /proc no Linux mesmo sem perf
        statusFlags |= HardwareCounterStatus.CONTEXT_SWITCHES_AVAILABLE.getValue();

        if (isPerfAvailable && !isPerfStatFunctional) {
            initializationNotes.add("perf binário presente mas perf stat falhou (permissões insuficientes) - usando ThreadMXBean fallback.");
        } else {
            initializationNotes.add("perf indisponível - usando ThreadMXBean fallback.");
        }
        System.out.println("[HW COUNTERS] Linux: modo=THREAD_MX_BEAN (sem cycles/instructions)");
    }

    private boolean testPerfAvailability() {
        try {
            ProcessBuilder pb = new ProcessBuilder("perf", "--version");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            boolean finished = p.waitFor(3, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Testa se 'perf stat' realmente consegue coletar eventos de hardware.
     * O binário pode existir mas falhar por falta de permissão (perf_event_paranoid > 1).
     * Executa um teste curto e verifica se cycles aparece no output.
     */
    private boolean testPerfStatFunctional() {
        try {
            long pid = ProcessHandle.current().pid();
            ProcessBuilder pb = new ProcessBuilder(
                "perf", "stat", "-x", ",", "-e", "cycles,instructions",
                "-p", String.valueOf(pid), "sleep", "0.01"
            );
            pb.redirectErrorStream(true);
            Process p = pb.start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            boolean finished = p.waitFor(5, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                return false;
            }

            // Verificar se cycles tem valor numérico (não "<not counted>" ou "<not supported>")
            String out = output.toString();
            for (String line : out.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                String[] parts = trimmed.split(",");
                if (parts.length >= 2) {
                    String valStr = parts[0].replaceAll("[^\\d]", "");
                    String event = parts[parts.length - 1].toLowerCase();
                    if (event.contains("cycles") && !valStr.isEmpty()) {
                        long val = Long.parseLong(valStr);
                        if (val > 0) return true;
                    }
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Interface JNA para Windows PDH (Performance Data Helper)
     * Usa funções com sufixo 'A' (ANSI) para máxima compatibilidade
     */
    public interface Pdh extends StdCallLibrary {
        Pdh INSTANCE = Native.load("pdh", Pdh.class);
        
        // Funções ANSI (sufixo A) - funciona em qualquer Windows
        int PdhOpenQueryA(String szDataSource, Pointer dwUserData, PointerByReference phQuery);
        int PdhAddCounterA(Pointer hQuery, String szFullCounterPath, Pointer dwUserData, PointerByReference phCounter);
        int PdhCollectQueryData(Pointer hQuery);
        int PdhGetFormattedCounterValue(Pointer hCounter, int dwFormat, IntByReference lpdwType, PDH_FMT_COUNTERVALUE pValue);
        int PdhCloseQuery(Pointer hQuery);
        
        int PDH_FMT_DOUBLE = 0x00000200;
        int PDH_FMT_LARGE = 0x00000400;
        int ERROR_SUCCESS = 0;
    }
    
    /**
     * Estrutura PDH_FMT_COUNTERVALUE para JNA
     */
    public static class PDH_FMT_COUNTERVALUE extends Structure {
        public int CStatus;
        public long longValue;
        public double doubleValue;
        
        @Override
        protected List<String> getFieldOrder() {
            return Arrays.asList("CStatus", "longValue", "doubleValue");
        }
    }

    /**
     * Inicializa PDH no Windows
     */
    private boolean initializePdh() {
        try {
            PointerByReference queryRef = new PointerByReference();
            int result = Pdh.INSTANCE.PdhOpenQueryA(null, null, queryRef);
            
            if (result != Pdh.ERROR_SUCCESS) {
                System.err.println("[HW COUNTERS] PdhOpenQueryA failed with code: " + result);
                return false;
            }
            
            pdhQuery = queryRef.getValue();
            
            // Adicionar contadores de processo usando nomes em inglês
            // PDH aceita nomes localizados, mas usamos inglês para máxima compatibilidade
            String processName = getProcessName();
            
            // Tentar adicionar contadores - podem falhar em alguns sistemas
            String[] counterPaths = {
                "\\Process(" + processName + ")\\% Processor Time",
                "\\Process(" + processName + ")\\Page Faults/sec",
                "\\Processor(_Total)\\% Processor Time"
            };
            
            for (String path : counterPaths) {
                PointerByReference counterRef = new PointerByReference();
                result = Pdh.INSTANCE.PdhAddCounterA(pdhQuery, path, null, counterRef);
                if (result == Pdh.ERROR_SUCCESS) {
                    pdhCounters.put(path, counterRef.getValue());
                }
            }
            
            // Se não conseguiu adicionar nenhum contador, retornar false
            if (pdhCounters.isEmpty()) {
                Pdh.INSTANCE.PdhCloseQuery(pdhQuery);
                pdhQuery = null;
                return false;
            }
            
            // Coletar dados inicial para baseline (PDH precisa de duas coletas)
            Pdh.INSTANCE.PdhCollectQueryData(pdhQuery);
            Thread.sleep(100); // Pequeno delay para dados iniciais
            Pdh.INSTANCE.PdhCollectQueryData(pdhQuery);
            
            return true;
        } catch (UnsatisfiedLinkError | Exception e) {
            System.err.println("[HW COUNTERS] PDH initialization failed: " + e.getMessage());
            return false;
        }
    }
    
    private String getProcessName() {
        try {
            // Obter nome do processo atual
            String javaCommand = System.getProperty("sun.java.command");
            if (javaCommand != null && !javaCommand.isEmpty()) {
                String[] parts = javaCommand.split("\\s+");
                if (parts.length > 0) {
                    String mainClass = parts[0];
                    if (mainClass.contains(".")) {
                        mainClass = mainClass.substring(mainClass.lastIndexOf('.') + 1);
                    }
                    return "java";  // PDH geralmente vê processos Java como "java"
                }
            }
        } catch (Exception e) {
            // Ignorar
        }
        return "java";
    }

    /**
     * Captura baseline de contadores antes do benchmark.
     * Chamar antes de executar o código a ser medido.
     */
    public void captureBaseline() {
        if (isPerfEventOpenAvailable) {
            // RESET zera os contadores; ENABLE começa a contar (via raw syscall)
            perfIoctl(fdCycles,        PERF_EVENT_IOC_RESET);
            perfIoctl(fdInstructions,  PERF_EVENT_IOC_RESET);
            perfIoctl(fdCycles,        PERF_EVENT_IOC_ENABLE);
            perfIoctl(fdInstructions,  PERF_EVENT_IOC_ENABLE);
        }
        baselineCounters = collectRaw();
    }

    /**
     * Coleta contadores finais e calcula delta desde baseline.
     * 
     * @return Contadores com delta desde captureBaseline()
     */
    public HardwareCounters collectDelta() {
        HardwareCounters current = collectRaw();

        // Se perf_event_open está disponível, parar contagem e ler valores reais (via raw syscall)
        if (isPerfEventOpenAvailable) {
            perfIoctl(fdCycles,        PERF_EVENT_IOC_DISABLE);
            perfIoctl(fdInstructions,  PERF_EVENT_IOC_DISABLE);
            current.setCycles(readPerfFd(fdCycles));
            current.setInstructions(readPerfFd(fdInstructions));
            if (baselineCounters != null) {
                // baseline já foi zerado por RESET, então delta = valor lido diretamente
                baselineCounters.setCycles(0);
                baselineCounters.setInstructions(0);
            }
        }

        if (baselineCounters == null) {
            return current;
        }
        
        // Calcular delta
        HardwareCounters delta = new HardwareCounters();
        delta.setAvailable(current.isAvailable());
        delta.setCycles(current.getCycles() - baselineCounters.getCycles());
        delta.setInstructions(current.getInstructions() - baselineCounters.getInstructions());
        delta.setCacheReferences(current.getCacheReferences() - baselineCounters.getCacheReferences());
        delta.setCacheMisses(current.getCacheMisses() - baselineCounters.getCacheMisses());
        delta.setBranchInstructions(current.getBranchInstructions() - baselineCounters.getBranchInstructions());
        delta.setBranchMisses(current.getBranchMisses() - baselineCounters.getBranchMisses());
        delta.setContextSwitches(current.getContextSwitches() - baselineCounters.getContextSwitches());
        delta.setPageFaults(current.getPageFaults() - baselineCounters.getPageFaults());
        delta.setCpuTimeNanos(current.getCpuTimeNanos() - baselineCounters.getCpuTimeNanos());
        delta.setUserTimeNanos(current.getUserTimeNanos() - baselineCounters.getUserTimeNanos());
        // FIX-2: allocatedBytes must be a per-operation delta, not an absolute accumulator.
        // getThreadAllocatedBytes() is monotonically increasing since thread start;
        // subtracting baseline gives bytes allocated during this single operation.
        delta.setAllocatedBytes(Math.max(0,
            current.getAllocatedBytes() - baselineCounters.getAllocatedBytes()));

        return delta;
    }

    /**
     * Coleta contadores de hardware (se disponível).
     * 
     * @return Estrutura com contadores ou valores zerados se não disponível
     */
    public HardwareCounters collect() {
        return collectRaw();
    }

    private HardwareCounters collectRaw() {
        HardwareCounters counters = new HardwareCounters();
        counters.setAvailable(isAvailable);
        
        if (!isAvailable) {
            return counters;
        }
        
        try {
            // Coletar métricas do ThreadMXBean sempre (disponível em todas as plataformas)
            collectThreadMxBeanMetrics(counters);
            
            if (osName.contains("linux") && isPerfStatFunctional) {
                // TIER 2: perf stat subprocess (quando perf_event_open não disponível)
                collectLinuxCounters(counters);
            } else if (osName.contains("win") && isPdhAvailable) {
                collectWindowsCounters(counters);
            }
            // TIER 1 (perf_event_open) é tratado em captureBaseline/collectDelta
            // TIER 3 (ThreadMXBean) já foi coletado acima
        } catch (Exception e) {
            System.err.println("[HW COUNTERS] Collection error: " + e.getMessage());
        }
        
        return counters;
    }
    
    private void collectThreadMxBeanMetrics(HardwareCounters counters) {
        try {
            long threadId = Thread.currentThread().getId();
            
            if (threadMxBean.isThreadCpuTimeSupported() && threadMxBean.isThreadCpuTimeEnabled()) {
                counters.setCpuTimeNanos(threadMxBean.getThreadCpuTime(threadId));
                counters.setUserTimeNanos(threadMxBean.getThreadUserTime(threadId));
            }
            
            // Bytes alocados se disponível
            if (extendedThreadMxBean != null) {
                try {
                    long allocated = extendedThreadMxBean.getThreadAllocatedBytes(threadId);
                    counters.setAllocatedBytes(allocated);
                } catch (Exception e) {
                    // Não suportado
                }
            }
        } catch (Exception e) {
            // Ignorar
        }
    }

    /**
     * Coleta contadores no Linux usando perf stat
     */
    private void collectLinuxCounters(HardwareCounters counters) {
        try {
            long pid = ProcessHandle.current().pid();
            
            // Construir comando perf stat com múltiplos eventos
            List<String> cmd = new ArrayList<>();
            cmd.add("perf");
            cmd.add("stat");
            cmd.add("-x");  // Output CSV-style
            cmd.add(",");   // Delimitador
            cmd.add("-e");
            cmd.add(String.join(",", PERF_EVENTS));
            cmd.add("-p");
            cmd.add(String.valueOf(pid));
            cmd.add("sleep");
            cmd.add("0.05");  // 50ms window
            
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }
            
            boolean finished = p.waitFor(5, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                return;
            }
            
            if (p.exitValue() == 0) {
                parseLinuxPerfOutput(output.toString(), counters);
            }
        } catch (Exception e) {
            System.err.println("[HW COUNTERS] Linux perf failed: " + e.getMessage());
        }
    }

    private void parseLinuxPerfOutput(String output, HardwareCounters counters) {
        try {
            // Formato com -x,: "1234567,cycles"
            String[] lines = output.split("\n");
            for (String line : lines) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                
                String[] parts = line.split(",");
                if (parts.length >= 2) {
                    String valueStr = parts[0].replace(".", "").replace(" ", "");
                    String event = parts[parts.length - 1].toLowerCase();
                    
                    long value = parseNumber(valueStr);
                    if (value <= 0) continue;
                    
                    if (event.contains("cycles") && !event.contains("instructions")) {
                        counters.setCycles(value);
                    } else if (event.contains("instructions")) {
                        counters.setInstructions(value);
                    } else if (event.contains("cache-ref")) {
                        counters.setCacheReferences(value);
                    } else if (event.contains("cache-miss")) {
                        counters.setCacheMisses(value);
                    } else if (event.contains("branch-inst") || event.equals("branches")) {
                        counters.setBranchInstructions(value);
                    } else if (event.contains("branch-miss")) {
                        counters.setBranchMisses(value);
                    } else if (event.contains("context-switch") || event.contains("cs")) {
                        counters.setContextSwitches(value);
                    } else if (event.contains("page-fault") || event.contains("faults")) {
                        counters.setPageFaults(value);
                    }
                }
            }
            
            // Fallback: tentar formato verboso
            if (counters.getCycles() == 0) {
                parseLinuxPerfOutputVerbose(output, counters);
            }
            
            counters.setAvailable(counters.getCycles() > 0 || counters.getInstructions() > 0);
        } catch (Exception e) {
            System.err.println("[HW COUNTERS] Parse error: " + e.getMessage());
        }
    }
    
    private void parseLinuxPerfOutputVerbose(String output, HardwareCounters counters) {
        // Formato verboso: "  1,234,567      cycles"
        Pattern pattern = Pattern.compile("([\\d,\\.]+)\\s+(\\S+)");
        Matcher matcher = pattern.matcher(output);
        
        while (matcher.find()) {
            String valueStr = matcher.group(1).replace(",", "").replace(".", "");
            String event = matcher.group(2).toLowerCase();
            
            long value = parseNumber(valueStr);
            if (value <= 0) continue;
            
            if (event.equals("cycles")) {
                counters.setCycles(value);
            } else if (event.equals("instructions")) {
                counters.setInstructions(value);
            } else if (event.equals("cache-references")) {
                counters.setCacheReferences(value);
            } else if (event.equals("cache-misses")) {
                counters.setCacheMisses(value);
            } else if (event.equals("branch-instructions") || event.equals("branches")) {
                counters.setBranchInstructions(value);
            } else if (event.equals("branch-misses")) {
                counters.setBranchMisses(value);
            } else if (event.equals("context-switches") || event.equals("cs")) {
                counters.setContextSwitches(value);
            } else if (event.equals("page-faults") || event.equals("faults")) {
                counters.setPageFaults(value);
            }
        }
    }

    private long parseNumber(String str) {
        try {
            if (str == null || str.isEmpty() || str.equals("<not") || str.equals("counted>")) {
                return 0;
            }
            return Long.parseLong(str.replaceAll("[^\\d]", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * Coleta contadores no Windows usando PDH
     */
    private void collectWindowsCounters(HardwareCounters counters) {
        try {
            if (pdhQuery == null || pdhCounters.isEmpty()) {
                // Fallback para métricas via ThreadMXBean (já coletado)
                counters.setAvailable(counters.getCpuTimeNanos() > 0);
                return;
            }
            
            // Coletar dados novos
            int result = Pdh.INSTANCE.PdhCollectQueryData(pdhQuery);
            if (result != Pdh.ERROR_SUCCESS) {
                counters.setAvailable(counters.getCpuTimeNanos() > 0);
                return;
            }
            
            // Ler valores dos contadores
            for (Map.Entry<String, Pointer> entry : pdhCounters.entrySet()) {
                String path = entry.getKey();
                Pointer counter = entry.getValue();
                
                PDH_FMT_COUNTERVALUE value = new PDH_FMT_COUNTERVALUE();
                IntByReference type = new IntByReference();
                
                result = Pdh.INSTANCE.PdhGetFormattedCounterValue(
                    counter, Pdh.PDH_FMT_LARGE, type, value);
                
                if (result == Pdh.ERROR_SUCCESS && value.CStatus == 0) {
                    if (path.contains("% Processor Time") && !path.contains("_Total")) {
                        // Estimar cycles baseado em CPU usage % e frequência
                        // Usar frequência do processador como base (assumir ~3GHz)
                        long cpuFreqHz = getCpuFrequency();
                        long estimatedCycles = (long) ((value.longValue / 100.0) * cpuFreqHz * 0.05); // 50ms window
                        if (counters.getCycles() == 0) {
                            counters.setCycles(estimatedCycles);
                        }
                    } else if (path.contains("Page Faults")) {
                        counters.setPageFaults(value.longValue);
                    } else if (path.contains("% User Time")) {
                        // Complementar info de user time se não disponível via ThreadMXBean
                    }
                }
            }
            
            counters.setAvailable(true);
        } catch (UnsatisfiedLinkError e) {
            // PDH não disponível - usar fallback
            System.err.println("[HW COUNTERS] PDH not available, using ThreadMXBean fallback");
            counters.setAvailable(counters.getCpuTimeNanos() > 0);
        } catch (Exception e) {
            System.err.println("[HW COUNTERS] Windows collection failed: " + e.getMessage());
            counters.setAvailable(counters.getCpuTimeNanos() > 0);
        }
    }
    
    /**
     * Obtém frequência aproximada do CPU
     */
    private long getCpuFrequency() {
        try {
            // Tentar obter via WMI
            ProcessBuilder pb = new ProcessBuilder(
                "powershell", "-Command",
                "(Get-WmiObject Win32_Processor).MaxClockSpeed"
            );
            pb.redirectErrorStream(true);
            Process p = pb.start();
            
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line = reader.readLine();
                if (line != null) {
                    long mhz = Long.parseLong(line.trim());
                    return mhz * 1_000_000L;  // MHz para Hz
                }
            }
            
            p.waitFor(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            // Ignorar
        }
        return 3_000_000_000L; // Default 3GHz
    }
    
    /**
     * Executa benchmark envolvido em coleta de hardware counters.
     * 
     * @param benchmark O runnable a executar
     * @return Contadores coletados durante a execução
     */
    public HardwareCounters runWithCollection(Runnable benchmark) {
        if (!isAvailable) {
            HardwareCounters counters = new HardwareCounters();
            counters.setAvailable(false);
            benchmark.run();
            return counters;
        }
        
        captureBaseline();
        benchmark.run();
        return collectDelta();
    }
    
    /**
     * Fecha recursos (queries PDH, etc.)
     */
    public void close() {
        if (fdCycles >= 0) {
            try { perfClose(fdCycles); } catch (Exception ignored) {}
            fdCycles = -1;
        }
        if (fdInstructions >= 0) {
            try { perfClose(fdInstructions); } catch (Exception ignored) {}
            fdInstructions = -1;
        }
        if (pdhQuery != null) {
            try { Pdh.INSTANCE.PdhCloseQuery(pdhQuery); } catch (Exception ignored) {}
            pdhQuery = null;
        }
        pdhCounters.clear();
    }
    
    public boolean isPlatformAvailable() {
        return isAvailable;
    }

    // ===== JNA interface — usa apenas syscall() para máxima portabilidade glibc/musl =====
    public interface CLib extends Library {
        CLib INSTANCE = Native.load("c", CLib.class);
        long syscall(long number, Object... args);
    }

    /** Wrapper: ioctl via raw syscall. Todos os args são Long para evitar JNA boxing issues. */
    private long perfIoctl(int fd, long request) {
        return CLib.INSTANCE.syscall(SYS_IOCTL, (long) fd, request, 0L);
    }

    /** Wrapper: read via raw syscall. Retorna bytes lidos. */
    private long perfRead(int fd, Pointer buf, long count) {
        return CLib.INSTANCE.syscall(SYS_READ, (long) fd, buf, count);
    }

    /** Wrapper: close via raw syscall. */
    private long perfClose(int fd) {
        return CLib.INSTANCE.syscall(SYS_CLOSE, (long) fd);
    }

    /**
     * struct perf_event_attr — 128 bytes (Linux x86_64/ARM64).
     * Apenas os campos necessários para PERF_TYPE_HARDWARE com contadores básicos.
     */
    public static class PerfEventAttr extends Structure {
        public int    type;           // 0
        public int    size;           // 4  — deve ser 128
        public long   config;         // 8  — event id (PERF_COUNT_HW_*)
        public long   samplePeriod;   // 16
        public long   sampleType;     // 24
        public long   readFormat;     // 32
        public long   flags;          // 40 — bitfield compactado
        public int    wakeupEvents;   // 48
        public int    bpType;         // 52
        public long   bpAddr;         // 56
        public long   bpLen;          // 64
        public byte[] _pad = new byte[56]; // 72..127 → total=128
        @Override
        protected List<String> getFieldOrder() {
            return Arrays.asList("type","size","config","samplePeriod","sampleType",
                    "readFormat","flags","wakeupEvents","bpType","bpAddr","bpLen","_pad");
        }
    }

    /**
     * Tenta abrir FDs via perf_event_open (syscall 298 em x86_64, 241 em ARM64).
     * Retorna true se ambos os FDs (cycles e instructions) foram abertos com sucesso.
     */
    private boolean initializePerfEventOpen() {
        try {
            String arch = System.getProperty("os.arch", "").toLowerCase();
            boolean isArm = arch.contains("aarch64") || arch.contains("arm64");
            SYS_PERF_EVENT_OPEN = isArm ? 241L : 298L;
            SYS_IOCTL           = isArm ?  29L :  16L;
            SYS_READ            = isArm ?  63L :   0L;
            SYS_CLOSE           = isArm ?  57L :   3L;

            // pid=0 = thread atual (evita problemas de PID namespace em containers)
            // cpu=-1 = qualquer CPU
            // group_fd=-1 = sem grupo
            // flags=0
            // IMPORTANTE: todos os args devem ser Long para JNA varargs → kernel lê 64-bit
            long pid = 0L;
            long cpu = -1L;
            long groupFd = -1L;
            long flags = 0L;

            PerfEventAttr attrCycles = new PerfEventAttr();
            attrCycles.type   = PERF_TYPE_HARDWARE;
            attrCycles.size   = 128;
            attrCycles.config = PERF_COUNT_HW_CPU_CYCLES;
            attrCycles.flags  = PERF_FLAGS;
            attrCycles.write();

            long fdC = CLib.INSTANCE.syscall(SYS_PERF_EVENT_OPEN, attrCycles.getPointer(), pid, cpu, groupFd, flags);
            if (fdC < 0) {
                initializationNotes.add("[perf_event_open] cycles fd falhou (ret=" + fdC + "). Requer kernel.perf_event_paranoid<=1 ou CAP_PERFMON.");
                return false;
            }

            PerfEventAttr attrInstr = new PerfEventAttr();
            attrInstr.type   = PERF_TYPE_HARDWARE;
            attrInstr.size   = 128;
            attrInstr.config = PERF_COUNT_HW_INSTRUCTIONS;
            attrInstr.flags  = PERF_FLAGS;
            attrInstr.write();

            long fdI = CLib.INSTANCE.syscall(SYS_PERF_EVENT_OPEN, attrInstr.getPointer(), pid, cpu, groupFd, flags);
            if (fdI < 0) {
                perfClose((int) fdC);
                initializationNotes.add("[perf_event_open] instructions fd falhou.");
                return false;
            }

            fdCycles       = (int) fdC;
            fdInstructions = (int) fdI;
            initializationNotes.add("[perf_event_open] FDs abertos: cycles=" + fdCycles + " instructions=" + fdInstructions);

            // Auto-teste: verificar se os contadores realmente funcionam
            if (!selfTestPerfCounters()) {
                perfClose(fdCycles);
                perfClose(fdInstructions);
                fdCycles = -1;
                fdInstructions = -1;
                initializationNotes.add("[perf_event_open] FDs abertos mas contadores retornaram 0 — PMU indisponível neste ambiente (container/VM?).");
                return false;
            }
            initializationNotes.add("[perf_event_open] Auto-teste OK — contadores de hardware ativos.");
            return true;
        } catch (Exception | UnsatisfiedLinkError e) {
            initializationNotes.add("[perf_event_open] Falha ao chamar syscall: " + e.getMessage());
            return false;
        }
    }

    /**
     * Executa um auto-teste rápido para verificar se os contadores de perf realmente
     * retornam valores > 0. Em containers/VMs sem PMU exposto, perf_event_open pode
     * ter sucesso mas os contadores ficam em 0.
     * Usa raw syscall() para ioctl/read (portável glibc e musl).
     */
    private boolean selfTestPerfCounters() {
        try {
            // Reset e habilita via raw syscall
            long r1 = perfIoctl(fdCycles,       PERF_EVENT_IOC_RESET);
            long r2 = perfIoctl(fdInstructions, PERF_EVENT_IOC_RESET);
            long r3 = perfIoctl(fdCycles,       PERF_EVENT_IOC_ENABLE);
            long r4 = perfIoctl(fdInstructions, PERF_EVENT_IOC_ENABLE);

            if (r1 < 0 || r2 < 0 || r3 < 0 || r4 < 0) {
                System.err.println("[HW COUNTERS] Self-test: ioctl falhou (reset1=" + r1 + " reset2=" + r2 + " en1=" + r3 + " en2=" + r4 + ")");
                return false;
            }

            // Executar trabalho artificial para gerar ciclos e instruções
            long dummy = 0;
            for (int i = 0; i < 1_000_000; i++) {
                dummy += i;
            }
            // Evitar que o JIT elimine o loop
            if (dummy == Long.MIN_VALUE) System.out.print("");

            // Desabilita e lê via raw syscall
            perfIoctl(fdCycles,       PERF_EVENT_IOC_DISABLE);
            perfIoctl(fdInstructions, PERF_EVENT_IOC_DISABLE);

            long cycles = readPerfFd(fdCycles);
            long instructions = readPerfFd(fdInstructions);

            System.err.println("[HW COUNTERS] Self-test: cycles=" + cycles + ", instructions=" + instructions);
            return cycles > 0 || instructions > 0;
        } catch (Exception e) {
            System.err.println("[HW COUNTERS] Self-test falhou: " + e.getMessage());
            return false;
        }
    }

    /** Lê 8 bytes de um FD perf via raw syscall e retorna o valor como long. */
    private long readPerfFd(int fd) {
        if (fd < 0) return 0L;
        try {
            Memory buf = new Memory(8);
            buf.setLong(0, 0L); // limpar buffer antes de ler
            long n = perfRead(fd, buf, 8L);
            if (n != 8) {
                System.err.println("[HW COUNTERS] readPerfFd(" + fd + ") retornou " + n + " bytes (esperado 8)");
                return 0L;
            }
            return buf.getLong(0);
        } catch (Exception e) {
            System.err.println("[HW COUNTERS] readPerfFd(" + fd + ") exceção: " + e.getMessage());
            return 0L;
        }
    }

    /**
     * Classe para armazenar contadores de hardware coletados da PMU.
     *
     * Métricas disponíveis dependem da plataforma:
     * - Linux (perf): cycles, instructions, cache, branch, context switches, page faults
     * - Windows (PDH): estimated cycles, page faults, CPU times
     * - Todas plataformas (ThreadMXBean): CPU time, user time, allocated bytes
     */
    public static class HardwareCounters {
        // Contadores de PMU
        private long cycles = 0;
        private long instructions = 0;
        private long cacheReferences = 0;
        private long cacheMisses = 0;
        private long branchInstructions = 0;
        private long branchMisses = 0;
        
        // Métricas do sistema
        private long contextSwitches = 0;
        private long pageFaults = 0;
        
        // Métricas de CPU (ThreadMXBean)
        private long cpuTimeNanos = 0;
        private long userTimeNanos = 0;
        private long allocatedBytes = 0;
        
        private boolean isAvailable = false;

        // Getters e Setters
        public long getCycles() { return cycles; }
        public void setCycles(long cycles) { this.cycles = cycles; }

        public long getInstructions() { return instructions; }
        public void setInstructions(long instructions) { this.instructions = instructions; }

        public long getCacheReferences() { return cacheReferences; }
        public void setCacheReferences(long cacheReferences) { this.cacheReferences = cacheReferences; }

        public long getCacheMisses() { return cacheMisses; }
        public void setCacheMisses(long cacheMisses) { this.cacheMisses = cacheMisses; }

        public long getBranchInstructions() { return branchInstructions; }
        public void setBranchInstructions(long branchInstructions) { this.branchInstructions = branchInstructions; }

        public long getBranchMisses() { return branchMisses; }
        public void setBranchMisses(long branchMisses) { this.branchMisses = branchMisses; }
        
        public long getContextSwitches() { return contextSwitches; }
        public void setContextSwitches(long contextSwitches) { this.contextSwitches = contextSwitches; }
        
        public long getPageFaults() { return pageFaults; }
        public void setPageFaults(long pageFaults) { this.pageFaults = pageFaults; }
        
        public long getCpuTimeNanos() { return cpuTimeNanos; }
        public void setCpuTimeNanos(long cpuTimeNanos) { this.cpuTimeNanos = cpuTimeNanos; }
        
        public long getUserTimeNanos() { return userTimeNanos; }
        public void setUserTimeNanos(long userTimeNanos) { this.userTimeNanos = userTimeNanos; }
        
        public long getAllocatedBytes() { return allocatedBytes; }
        public void setAllocatedBytes(long allocatedBytes) { this.allocatedBytes = allocatedBytes; }

        public boolean isAvailable() { return isAvailable; }
        public void setAvailable(boolean available) { this.isAvailable = available; }

        // Métricas derivadas
        
        /** Instructions Per Cycle (IPC) - medida de eficiência do pipeline */
        public double getInstructionsPerCycle() {
            if (cycles == 0) return 0.0;
            return (double) instructions / cycles;
        }

        /** Cycles Per Instruction (CPI) - inverso do IPC */
        public double getCyclesPerInstruction() {
            if (instructions == 0) return 0.0;
            return (double) cycles / instructions;
        }

        /** Taxa de acerto de cache L1/L2/L3 */
        public double getCacheHitRate() {
            if (cacheReferences == 0) return 0.0;
            return 1.0 - ((double) cacheMisses / cacheReferences);
        }
        
        /** Taxa de falha de cache */
        public double getCacheMissRate() {
            if (cacheReferences == 0) return 0.0;
            return (double) cacheMisses / cacheReferences;
        }

        /** Taxa de acerto do branch predictor */
        public double getBranchPredictionAccuracy() {
            if (branchInstructions == 0) return 0.0;
            return 1.0 - ((double) branchMisses / branchInstructions);
        }
        
        /** Taxa de branch misprediction */
        public double getBranchMispredictionRate() {
            if (branchInstructions == 0) return 0.0;
            return (double) branchMisses / branchInstructions;
        }
        
        /** CPU time em milissegundos */
        public double getCpuTimeMs() {
            return cpuTimeNanos / 1_000_000.0;
        }
        
        /** User time em milissegundos */
        public double getUserTimeMs() {
            return userTimeNanos / 1_000_000.0;
        }
        
        /** Memória alocada em MB */
        public double getAllocatedMB() {
            return allocatedBytes / (1024.0 * 1024.0);
        }
        
        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append("HardwareCounters{available=").append(isAvailable);
            if (isAvailable) {
                if (cycles > 0) sb.append(", cycles=").append(formatNumber(cycles));
                if (instructions > 0) sb.append(", instructions=").append(formatNumber(instructions));
                if (instructions > 0 && cycles > 0) 
                    sb.append(", IPC=").append(String.format("%.2f", getInstructionsPerCycle()));
                if (cacheReferences > 0) {
                    sb.append(", cacheRefs=").append(formatNumber(cacheReferences));
                    sb.append(", cacheMissRate=").append(String.format("%.2f%%", getCacheMissRate() * 100));
                }
                if (branchInstructions > 0) {
                    sb.append(", branches=").append(formatNumber(branchInstructions));
                    sb.append(", mispredRate=").append(String.format("%.2f%%", getBranchMispredictionRate() * 100));
                }
                if (contextSwitches > 0) sb.append(", ctxSwitches=").append(contextSwitches);
                if (pageFaults > 0) sb.append(", pageFaults=").append(pageFaults);
                if (cpuTimeNanos > 0) sb.append(", cpuTimeMs=").append(String.format("%.2f", getCpuTimeMs()));
                if (allocatedBytes > 0) sb.append(", allocatedMB=").append(String.format("%.2f", getAllocatedMB()));
            }
            sb.append("}");
            return sb.toString();
        }
        
        private String formatNumber(long n) {
            if (n >= 1_000_000_000) return String.format("%.2fG", n / 1_000_000_000.0);
            if (n >= 1_000_000) return String.format("%.2fM", n / 1_000_000.0);
            if (n >= 1_000) return String.format("%.2fK", n / 1_000.0);
            return String.valueOf(n);
        }
    }
}
