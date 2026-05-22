package crossruntimebench.system;

import crossruntimebench.models.BenchmarkResult;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.RuntimeMXBean;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Captura contexto de execução para reproducibilidade.
 * 
 * Documentação (Cap 09): Documentação do Ambiente
 * =================================================
 * 
 * Um benchmark reproduzível requer documentação completa do ambiente.
 * 
 * Fatores que afetam performance:
 * - Hardware: CPU modelo/cores, RAM disponível, frequência
 * - Software: SO versão, JVM versão, compilador
 * - Configuração: flags JVM, timezone, locale
 * - Momento: carga do sistema, temperatura
 * 
 * Exemplo de captura:
 * ```java
 * var context = SystemContextCapture.capture();
 * System.out.println(context);
 * // CPU: Intel Core i7-9700K (8 cores)
 * // RAM: 32GB total
 * // JVM: OpenJDK 21 (HotSpot)
 * // OS: Windows 10 Build 19044
 * ```
 */
public class SystemContextCapture {
    
    /**
     * Captura contexto de execução atual.
     */
    public static Map<String, String> capture() {
        Map<String, String> context = new LinkedHashMap<>();
        
        // Informações de Hardware
        context.putAll(captureHardware());
        
        // Informações de SO
        context.putAll(captureOperatingSystem());
        
        // Informações de JVM
        context.putAll(captureJvm());
        
        // Memória disponível
        context.putAll(captureMemory());
        
        // Timestamp
        context.put("capture.timestamp", Instant.now().toString());
        
        return context;
    }
    
    /**
     * Capture informações de hardware.
     */
    private static Map<String, String> captureHardware() {
        Map<String, String> hw = new LinkedHashMap<>();
        
        try {
            OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
            
            hw.put("hardware.cpu.count", String.valueOf(osBean.getAvailableProcessors()));
            
            // Tentar obter system load (pode não estar disponível em todos os SO)
            try {
                double load = osBean.getSystemLoadAverage();
                if (load >= 0) {
                    hw.put("hardware.system.load", String.format("%.2f", load));
                }
            } catch (Exception e) {
                // Ignore
            }
            
            // Tentar obter nome do processador (pode não estar disponível)
            String cpuModel = System.getenv("PROCESSOR_IDENTIFIER");
            if (cpuModel == null) {
                cpuModel = getCpuModel();
            }
            if (cpuModel != null) {
                hw.put("hardware.cpu.model", cpuModel);
            }
        } catch (Exception e) {
            hw.put("hardware.error", e.getMessage());
        }
        
        return hw;
    }
    
    /**
     * Tenta obter modelo do processador.
     * Funciona melhor em Linux via /proc/cpuinfo
     */
    private static String getCpuModel() {
        try {
            // Linux: /proc/cpuinfo
            java.nio.file.Path procCpuInfo = java.nio.file.Paths.get("/proc/cpuinfo");
            if (java.nio.file.Files.exists(procCpuInfo)) {
                String content = new String(java.nio.file.Files.readAllBytes(procCpuInfo));
                String[] lines = content.split("\n");
                for (String line : lines) {
                    if (line.startsWith("model name")) {
                        return line.split(":\\s*")[1];
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
    
    /**
     * Captura informações do SO.
     */
    private static Map<String, String> captureOperatingSystem() {
        Map<String, String> os = new LinkedHashMap<>();
        
        os.put("os.name", System.getProperty("os.name"));
        os.put("os.version", System.getProperty("os.version"));
        os.put("os.arch", System.getProperty("os.arch"));
        
        // Timezone e Locale
        os.put("os.timezone", java.time.ZoneId.systemDefault().toString());
        os.put("os.locale", java.util.Locale.getDefault().toString());
        
        return os;
    }
    
    /**
     * Captura informações de JVM.
     */
    private static Map<String, String> captureJvm() {
        Map<String, String> jvm = new LinkedHashMap<>();

        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();

        jvm.put("jvm.version", System.getProperty("java.version"));
        jvm.put("jvm.vendor", System.getProperty("java.vendor"));
        jvm.put("jvm.vmname", System.getProperty("java.vm.name"));
        jvm.put("jvm.vmversion", System.getProperty("java.vm.version"));

        // Flags JVM
        String jvmArgs = String.join(" ", runtime.getInputArguments());
        if (!jvmArgs.isEmpty()) {
            jvm.put("jvm.args", jvmArgs);
        }

        // Uptime (útil para saber se sistema acabou de iniciar)
        jvm.put("jvm.uptime.ms", String.valueOf(runtime.getUptime()));

        // AUDIT-FIX A-5: Registrar o(s) GC(s) ativos pelo nome.
        // Sem isso não é possível saber se G1GC, ZGC ou ParallelGC estava ativo
        // apenas lendo o JSON — importante para reprodutibilidade e defesa.
        try {
            java.util.List<java.lang.management.GarbageCollectorMXBean> gcBeans =
                ManagementFactory.getGarbageCollectorMXBeans();
            StringBuilder gcNames = new StringBuilder();
            for (java.lang.management.GarbageCollectorMXBean bean : gcBeans) {
                if (gcNames.length() > 0) gcNames.append(", ");
                gcNames.append(bean.getName());
            }
            jvm.put("jvm.gc.collectors", gcNames.toString());
        } catch (Exception ignored) {
            jvm.put("jvm.gc.collectors", "unknown");
        }

        return jvm;
    }
    
    /**
     * Captura informações de memória.
     */
    private static Map<String, String> captureMemory() {
        Map<String, String> mem = new LinkedHashMap<>();
        
        try {
            // JVM Heap
            Runtime runtime = Runtime.getRuntime();
            long heapMax = runtime.maxMemory();
            long heapUsed = runtime.totalMemory() - runtime.freeMemory();
            
            mem.put("jvm.heap.max.mb", String.valueOf(heapMax / 1_000_000));
            mem.put("jvm.heap.used.mb", String.valueOf(heapUsed / 1_000_000));
            
            // Tentar obter memória do SO (pode não estar disponível)
            try {
                com.sun.management.OperatingSystemMXBean sunOsBean = 
                    (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
                
                long totalMemory = sunOsBean.getTotalPhysicalMemorySize();
                long freeMemory = sunOsBean.getFreePhysicalMemorySize();
                
                mem.put("memory.total.gb", String.format("%.2f", totalMemory / 1e9));
                mem.put("memory.free.gb", String.format("%.2f", freeMemory / 1e9));
                mem.put("memory.available.percent", 
                        String.format("%.1f", 100.0 * freeMemory / totalMemory));
            } catch (Exception e) {
                mem.put("memory.warning", "Memória do SO não disponível: " + e.getMessage());
            }
        } catch (Exception e) {
            mem.put("memory.error", e.getMessage());
        }
        
        return mem;
    }
    
    /**
     * Adiciona contexto de sistema a BenchmarkResult.
     */
    public static void enrichResult(BenchmarkResult result) {
        Map<String, String> context = capture();
        
        // Serializar como JSON para armazenar em resultado
        context.forEach((key, value) -> {
            // Adicionar como metadado do resultado
            // (implementação depende de BenchmarkResult)
        });
    }
    
    /**
     * Formata contexto como string legível.
     */
    public static String formatContext(Map<String, String> context) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== System Context ===\n");
        
        context.forEach((key, value) -> {
            sb.append(String.format("%-30s: %s\n", key, value));
        });
        
        return sb.toString();
    }
    
    /**
     * Valida se ambiente é adequado para benchmarking.
     */
    public static java.util.List<String> validateBenchmarkEnvironment() {
        java.util.List<String> warnings = new java.util.ArrayList<>();
        
        Map<String, String> context = capture();
        
        // Aviso: Muitos processos rodando
        try {
            double load = Double.parseDouble(context.get("hardware.system.load"));
            if (load > 2.0) {
                warnings.add("⚠️ Carga do sistema alta (" + load + "). Benchmarks podem ser afetados.");
            }
        } catch (Exception ignored) {
        }
        
        // Aviso: Pouca memória livre
        try {
            double available = Double.parseDouble(
                context.get("memory.available.percent").replace("%", ""));
            if (available < 20) {
                warnings.add("⚠️ Memória disponível baixa (" + available + "%). Podem ocorrer swaps.");
            }
        } catch (Exception ignored) {
        }
        
        // Aviso: JVM recém iniciada (warmup incompleto)
        try {
            long uptime = Long.parseLong(context.get("jvm.uptime.ms"));
            if (uptime < 5000) {
                warnings.add("⚠️ JVM recém iniciada (" + uptime + "ms). Pode não estar em estado estável.");
            }
        } catch (Exception ignored) {
        }
        
        return warnings;
    }
    
    /**
     * Retorna uma "assinatura" do ambiente para reproducibilidade.
     */
    public static String generateEnvironmentSignature() {
        Map<String, String> context = capture();
        
        // Criar hash dos dados ambientais importantes
        String sig = String.format(
            "%s_%s_%s_%s",
            context.getOrDefault("hardware.cpu.count", "unknown"),
            context.getOrDefault("os.name", "unknown"),
            context.getOrDefault("jvm.version", "unknown"),
            context.getOrDefault("memory.total.gb", "unknown")
        );
        
        return sig;
    }
}
