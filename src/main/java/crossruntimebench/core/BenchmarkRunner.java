package crossruntimebench.core;

import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.metrics.*;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.models.BenchmarkExport;
import crossruntimebench.statistics.StatisticalAnalysis;
import crossruntimebench.statistics.OutlierFilterResult;
import crossruntimebench.statistics.AnomalyDetection;
import crossruntimebench.system.SystemContextCapture;
import crossruntimebench.utils.HighPrecisionTimer;
import crossruntimebench.warmup.WarmupManager;
import java.lang.management.*;
import java.io.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Motor principal de execução de benchmarks para a plataforma Java.
 *
 * Implementa o mesmo pipeline de 8 fases da versão C#, adaptado para as
 * particularidades da JVM: MXBeans para métricas de GC, System.nanoTime()
 * para temporização e osMxBean.getProcessCpuTime() para uso de CPU.
 *
 * Pipeline de execução:
 *   Fase 0 — Captura contexto do sistema (OS, JVM, CPU)
 *   Fase 1 — Aplica CPU affinity (reduz variância em 15-30%)
 *   Fase 2 — Warmup adaptativo (estabiliza JIT antes de medir)
 *   Fase 3 — Limpeza do GC (estado determinístico antes das medições)
 *   Fase 4 — Loop de medição (tempo em ns + hardware counters por iteração)
 *   Fase 5 — Filtragem de outliers (IQR, MAD ou ZScore)
 *   Fase 6 — Estatística descritiva via algoritmo de Welford
 *   Fase 7 — Intervalo de confiança 95% via distribuição t-Student
 *   Fase 8 — Detecção de anomalias (drift temporal, GC irregular, throttling)
 *
 * Interpretação do CV% (Coeficiente de Variação):
 *   Menor que 2%  → Excelente: resultado muito confiável
 *   2% a 5%       → Bom: confiável para a maioria dos casos
 *   5% a 10%      → Aceitável: variação moderada
 *   Maior que 10% → Ruim: considere BenchmarkConfig.HIGH_PRECISION
 */
public class BenchmarkRunner {
    private final BenchmarkConfig config;
    private final SystemMetricsCollector metrics;
    private final WarmupManager warmupManager;
    private final HardwareCountersCollector hardwareCounters;
    private final boolean verbose;
    
    // MXBeans para métricas de sistema
    private final MemoryMXBean memoryMxBean;
    private final List<GarbageCollectorMXBean> gcMxBeans;
    private final com.sun.management.OperatingSystemMXBean osMxBean;

    public BenchmarkRunner(BenchmarkConfig config) {
        this.config = config != null ? config : BenchmarkConfig.DEFAULT;
        this.metrics = new SystemMetricsCollector();
        this.warmupManager = new WarmupManager(this.config);
        this.hardwareCounters = new HardwareCountersCollector();
        this.verbose = this.config.getLogLevel() == BenchmarkConfig.LogLevel.VERBOSE;
        
        // Inicializar MXBeans para métricas de sistema (igual C#)
        this.memoryMxBean = ManagementFactory.getMemoryMXBean();
        this.gcMxBeans = ManagementFactory.getGarbageCollectorMXBeans();
        OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
        this.osMxBean = (osBean instanceof com.sun.management.OperatingSystemMXBean) 
            ? (com.sun.management.OperatingSystemMXBean) osBean 
            : null;
    }

    /**
     * Executa o pipeline completo de benchmark e retorna o resultado com todas as métricas.
     *
     * @param action Código a ser medido (qualquer implementação de Runnable)
     * @return BenchmarkResult com todas as métricas coletadas
     */
    public BenchmarkResult run(Runnable action) {
        if (action == null) {
            throw new IllegalArgumentException("action cannot be null");
        }
        
        if (verbose) {
            System.err.println("[BENCHMARK] Iniciando execução");
            System.err.println(config.toString());
        }

        // ==================== FASE 0: CONTEXTO DO SISTEMA ====================
        // Por que existe: um benchmark sem contexto é inútil para comparação.
        // O mesmo código pode ter resultados muito diferentes em versões diferentes
        // da JVM, em hardware diferente ou com GC diferente (G1GC vs ZGC).
        // Registrar OS, versão da JVM, modelo de CPU e GC ativo garante que
        // qualquer pessoa que leia o resultado saiba exatamente em qual ambiente
        // ele foi produzido — tornando os dados reproduzíveis e comparáveis.
        Map<String, String> systemContext = SystemContextCapture.capture();

        List<String> envWarnings = SystemContextCapture.validateBenchmarkEnvironment();
        if (!envWarnings.isEmpty()) {
            if (verbose) {
                System.err.println("[ENVIRONMENT WARNINGS]");
                envWarnings.forEach(w -> System.err.println("  " + w));
            }
        }

        // ==================== FASE 1: CPU AFFINITY (fixação de núcleo) ====================
        // Por que existe: em um processador moderno com vários núcleos, a JVM decide
        // livremente em qual núcleo cada thread executa. Cada vez que a thread troca
        // de núcleo, o cache do processador (L1/L2) precisa ser recarregado do zero,
        // adicionando latência variável sem qualquer relação com o código sendo testado.
        //
        // Por que é importante: fixar a thread em núcleos específicos mantém o cache
        // "aquecido" durante todo o benchmark, reduzindo a variância em 15 a 30%.
        // Sem essa fase, parte da variação no resultado vem do hardware, não do código.
        if (config.isEnableCpuAffinity() && config.getCpuAffinity() != null) {
            boolean success = CpuAffinityManager.setCpuAffinity(config.getCpuAffinity());
            if (verbose) {
                System.err.printf("[CPU AFFINITY] %s cores %s%n",
                    success ? "Pinned to" : "Failed to pin to",
                    Arrays.toString(config.getCpuAffinity()));
            }
        }

        // ==================== FASE 2: WARMUP ADAPTATIVO ====================
        // Por que existe: a JVM não executa bytecode diretamente. Ela usa um JIT
        // (Just-In-Time compiler) que começa gerando código genérico e rápido de
        // produzir, mas lento de executar. Após algumas centenas de chamadas, o
        // JIT recompila o método com otimizações agressivas (inlining, eliminação
        // de código morto, vetorização). Medir antes disso é medir o compilador,
        // não o algoritmo.
        //
        // Por que é importante: o warmup garante que, quando a medição começa, o
        // código já está no estado otimizado final. O mínimo de 500 iterações existe
        // porque testes mostraram que declarar estabilidade antes disso ainda captura
        // código não otimizado, causando drift de até 80% durante a medição.
        crossruntimebench.warmup.WarmupResult warmupResult = warmupManager.executeAdaptiveWarmup(action);
        if (verbose) {
            System.err.println("   " + warmupResult);
        }

        // ==================== FASE 3: LIMPEZA DO GARBAGE COLLECTOR (GC) ====================
        // Por que existe: a JVM gerencia memória automaticamente. Quando o GC decide
        // liberar memória, ele pode pausar todas as threads por alguns milissegundos
        // (pausa "stop-the-world"). Se isso ocorrer no meio de uma iteração, aquela
        // medição incluirá o tempo da pausa, que pode ser muito maior que o tempo real
        // do código.
        //
        // Por que é importante: chamar System.gc() duas vezes antes de medir (com uma
        // pequena pausa entre as chamadas) força a JVM a liberar tudo o que acumulou
        // durante o warmup. Isso reduz drasticamente a chance de uma coleta espontânea
        // contaminar as medições reais.
        warmupManager.cleanState();
        if (config.isForceGc()) {
            System.gc();
            try { Thread.sleep(10); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            System.gc();
            try {
                Thread.sleep(config.getGcWaitTimeMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        // Snapshot inicial: fotografa o estado de memória, CPU e GC neste exato
        // momento. Ao final das medições, um segundo snapshot será tirado e a
        // diferença entre os dois (delta) representará o consumo real do benchmark.
        long startHeap = memoryMxBean.getHeapMemoryUsage().getUsed();
        long startNonHeap = memoryMxBean.getNonHeapMemoryUsage().getUsed();
        // P1-002: Capture RSS, private, and paged memory before measurement
        long startRss = getRssBytes();
        long startPrivateMemory = getPrivateMemoryBytes();
        long startPagedMemory = getPagedMemoryBytes();
        long[] startGcCounts = getGcCounts();
        // FIX J-2: osMxBean.getProcessCpuTime() já retorna tempo TOTAL (user + kernel).
        // Não há API JVM padrão para separar user e system time.
        // startSystemTimeNs removido — o delta total é suficiente para cpu_cpuPercent.
        long startUserTimeNs = osMxBean != null ? osMxBean.getProcessCpuTime() : 0;
        long startTotalCpuNs = startUserTimeNs;
        long wallClockStart = System.nanoTime();

        // ==================== FASE 4: LOOP DE MEDIÇÃO ====================
        // Por que existe: uma única medição de tempo não é confiável. Qualquer
        // evento externo pontual (interrupção do SO, spike de rede, GC espontâneo)
        // pode inflar aquela única medição. Executar centenas ou milhares de vezes
        // e analisar a distribuição completa é o que transforma uma observação
        // casual em dado científico.
        //
        // O que é capturado em cada iteração:
        //   - Tempo em nanosegundos via System.nanoTime(), que usa o timer de alta
        //     precisão do sistema operacional.
        //   - Hardware counters: contadores físicos dentro do processador que
        //     registram ciclos de clock, instruções executadas e falhas de cache.
        //
        // Por que é importante: medir individualmente cada iteração permite calcular
        // variância real, detectar outliers e identificar drift temporal — coisas
        // impossíveis de ver com uma única medição agregada.
        List<Long> measurements = new ArrayList<>();
        List<HardwareCountersCollector.HardwareCounters> hardwareSnapshots = new ArrayList<>();
        long measurementStartTime = System.currentTimeMillis();

        for (int i = 0; i < config.getMeasurementIterations(); i++) {
            hardwareCounters.captureBaseline();

            long start = HighPrecisionTimer.getTimestamp();
            action.run();
            long end = HighPrecisionTimer.getTimestamp();

            HardwareCountersCollector.HardwareCounters hwDelta = hardwareCounters.collectDelta();

            long elapsedNs = HighPrecisionTimer.elapsedNanoseconds(start, end);
            measurements.add(elapsedNs);
            hardwareSnapshots.add(hwDelta);

            long elapsedMs = System.currentTimeMillis() - measurementStartTime;
            if (elapsedMs > 60000) {
                if (verbose) {
                    System.err.printf("[MEASUREMENT] Timeout após %d iterações%n", i + 1);
                }
                break;
            }
        }

        // Snapshot final: a diferença entre este snapshot e o inicial (delta)
        // representa o consumo real de memória, CPU e GC durante as medições.
        long wallClockEnd = System.nanoTime();
        long endHeap = memoryMxBean.getHeapMemoryUsage().getUsed();
        long endNonHeap = memoryMxBean.getNonHeapMemoryUsage().getUsed();
        // P1-002: Capture RSS, private, and paged memory after measurement
        long endRss = getRssBytes();
        long endPrivateMemory = getPrivateMemoryBytes();
        long endPagedMemory = getPagedMemoryBytes();
        long[] endGcCounts = getGcCounts();
        // FIX J-2: igual ao início — total já inclui user + kernel.
        long endUserTimeNs = osMxBean != null ? osMxBean.getProcessCpuTime() : 0;
        long endTotalCpuNs = endUserTimeNs;
        double wallClockMs = (wallClockEnd - wallClockStart) / 1_000_000.0;

        if (verbose) {
            System.err.printf("[MEASUREMENT] Coletadas %d iterações em %.2fs%n",
                measurements.size(),
                (System.currentTimeMillis() - measurementStartTime) / 1000.0);
        }

        // ==================== FASE 5: FILTRAGEM DE OUTLIERS ====================
        // Durante as medições, alguns tempos serão anormalmente altos por causas
        // externas ao código (ex: o SO interrompeu a thread, o GC rodou naquele
        // instante). Esses valores precisam ser removidos para não distorcer a média.
        //
        // O método padrão é o IQR (Intervalo Interquartílico), criado por John Tukey:
        //   1. Ordene as medições do menor ao maior valor.
        //   2. Q1 = valor na posição 25% da lista (primeiro quartil).
        //   3. Q3 = valor na posição 75% da lista (terceiro quartil).
        //   4. IQR = Q3 - Q1 (faixa central onde estão os 50% mais típicos).
        //   5. Descarte qualquer medição abaixo de (Q1 - 1,5×IQR) ou acima de
        //      (Q3 + 1,5×IQR).
        //
        // A vantagem do IQR é que ele não assume distribuição normal dos dados —
        // o que raramente acontece em benchmarks reais.
        List<Long> finalMeasurements = measurements;
        int outliersRemoved = 0;
        
        if (config.isFilterOutliers() && measurements.size() >= 3) {
            double[] doubles = measurements.stream().mapToDouble(Long::doubleValue).toArray();
            OutlierFilterResult filtered = StatisticalAnalysis.filterOutliers(doubles, config.getOutlierFilter());
            finalMeasurements = Arrays.stream(filtered.getFilteredMeasurements())
                .mapToLong(d -> (long) d)
                .boxed()
                .collect(Collectors.toList());
            outliersRemoved = filtered.getRemovedOutliers().length;
        }

        // ==================== FASE 6: ESTATÍSTICA DESCRITIVA ====================
        // Com os outliers removidos, calculamos as estatísticas finais.
        // Usamos o Algoritmo de Welford (1962) em vez da fórmula clássica (Σx² - n×x̄²).
        //
        // Por que não usar a fórmula clássica?
        //   Medições em nanosegundos chegam à casa de milhões. A fórmula clássica
        //   eleva esses valores ao quadrado (gerando números na casa de 10^14),
        //   soma tudo e subtrai outro número igualmente gigante. Quando dois números
        //   enormes e muito próximos são subtraídos, o computador perde precisão
        //   nas casas decimais — fenômeno chamado "cancelamento catastrófico".
        //
        // Como o Welford resolve isso?
        //   Ele atualiza a média e a variância incrementalmente a cada nova medição,
        //   mantendo os números sempre pequenos e gerenciáveis. Nunca há acúmulo de
        //   valores gigantes, então a precisão é mantida do início ao fim.
        List<Long> sorted = finalMeasurements.stream().sorted().collect(Collectors.toList());
        int n = finalMeasurements.size();

        double mean = 0;
        double m2 = 0;
        for (int i = 0; i < n; i++) {
            double x = finalMeasurements.get(i);
            double delta = x - mean;
            mean += delta / (i + 1);
            double delta2 = x - mean;
            m2 += delta * delta2;
        }

        // Correção de Bessel (divisor N-1): produz estimativa não enviesada
        // da variância para amostras (em vez da variância da população).
        double variance = n > 1 ? m2 / (n - 1) : 0;
        double stdDev = Math.sqrt(variance);
        double cv = mean > 0 ? (stdDev / mean) * 100.0 : 0;

        double median = n % 2 == 0
            ? (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0
            : sorted.get(n / 2);
        long min = finalMeasurements.stream().mapToLong(Long::longValue).min().orElse(0);
        long max = finalMeasurements.stream().mapToLong(Long::longValue).max().orElse(0);
        double throughput = 1_000_000_000.0 / mean;

        // ==================== FASE 7: INTERVALO DE CONFIANÇA 95% ====================
        // Por que existe: a média calculada é uma estimativa das amostras coletadas,
        // não necessariamente o tempo "verdadeiro" do código em todas as execuções.
        // O intervalo de confiança quantifica essa incerteza.
        //
        // IC = média ± (t × Erro Padrão), onde Erro Padrão = desvio padrão / √n
        //
        // Usa a distribuição t-Student (e não o z-score da distribuição normal)
        // porque o t-Student é mais conservador para amostras finitas: quanto menor
        // o número de amostras, mais largo ele faz o intervalo, refletindo honestamente
        // a incerteza maior. Isso permite comparar dois benchmarks de forma rigorosa:
        // se os intervalos se sobrepõem, a diferença pode não ser real.
        int sampleCount = finalMeasurements.size();
        double standardError = stdDev / Math.sqrt(sampleCount);
        double tValue95 = StatisticalAnalysis.getTValueStatic(sampleCount - 1);  // t-distribution
        double marginOfError = tValue95 * standardError;
        double ciLower = Math.max(0, mean - marginOfError);
        double ciUpper = mean + marginOfError;
        double marginOfErrorPercent = mean > 0 ? (marginOfError / mean) * 100 : 0;

        BenchmarkResult.HardwareCountersMetrics aggregatedHW = aggregateHardwareCounters(hardwareSnapshots);

        // CPU% normalizado por número de núcleos.
        // Sem essa divisão, um processo single-thread em 16 núcleos reportaria
        // até 1600% de CPU — valor inútil e incompatível com C# e Node.js.
        // Nota: osMxBean.getProcessCpuTime() retorna tempo total (user + kernel
        // combinados), diferentemente do C# que separa os dois. Por isso a variável
        // se chama cpuUserDeltaMs mas representa o tempo total do processo.
        double cpuUserDeltaMs = (endUserTimeNs - startUserTimeNs) / 1_000_000.0;  // ns to ms
        double cpuTotalDeltaMs = cpuUserDeltaMs;  // total = user+kernel via osMxBean
        int processorCount = Runtime.getRuntime().availableProcessors();
        double cpuPercent = wallClockMs > 0 
            ? (cpuTotalDeltaMs / (wallClockMs * processorCount)) * 100 
            : 0;
        // Limitar a 100% (já normalizado por core)
        cpuPercent = Math.min(cpuPercent, 100.0);

        // ==================== CONSTRUIR RESULTADO ====================
        BenchmarkResult result = new BenchmarkResult();
        
        // Timing basics (nanosegundos)
        result.setMeanNs((long) mean);
        result.setMedianNs((long) median);
        result.setMinNs(min);
        result.setMaxNs(max);
        result.setStdDevNs((long) stdDev);
        result.setCvPercent(cv);
        result.setSampleCount(sampleCount);
        
        // Timing nested structure
        BenchmarkResult.TimingData timing = new BenchmarkResult.TimingData(
            (long) mean, (long) median, (long) stdDev, min, max
        );
        result.setTimingData(timing);
        
        // Throughput (ops/sec)
        BenchmarkResult.ThroughputMetrics throughputMetrics = new BenchmarkResult.ThroughputMetrics();
        throughputMetrics.opsPerSecond = throughput;
        throughputMetrics.opsPerMs = throughput / 1000.0;
        throughputMetrics.nsPerOp = mean;
        result.setThroughput(throughputMetrics);
        
        // Math.max(0, delta): o GC pode liberar memória durante a medição (compactação
        // de heap), tornando o delta negativo. Bytes negativos não fazem sentido;
        // o correto é tratar esse caso como zero alocação líquida.
        BenchmarkResult.MemoryMetrics memory = new BenchmarkResult.MemoryMetrics();
        memory.heapUsedBytes        = Math.max(0, endHeap           - startHeap);
        memory.heapMaxBytes         = memoryMxBean.getHeapMemoryUsage().getMax();
        memory.nonHeapUsedBytes     = Math.max(0, endNonHeap        - startNonHeap);
        memory.rssBytes             = Math.max(0, endRss            - startRss);
        memory.privateMemoryBytes   = Math.max(0, endPrivateMemory  - startPrivateMemory);
        memory.pagedMemoryBytes     = Math.max(0, endPagedMemory    - startPagedMemory);
        result.setMemory(memory);
        
        // CPU metrics
        BenchmarkResult.CpuMetrics cpu = new BenchmarkResult.CpuMetrics();
        cpu.userTimeNs = (long) (cpuUserDeltaMs * 1_000_000);  // Convert ms to ns (P1-001 patch)
        cpu.cpuUsagePercent = Math.max(0, cpuPercent);
        result.setCpu(cpu);
        
        // GC metrics (número de coletas por geração durante a medição)
        BenchmarkResult.GcMetrics gc = new BenchmarkResult.GcMetrics();
        gc.gen0Collections = endGcCounts[0] - startGcCounts[0];
        gc.gen1Collections = endGcCounts[1] - startGcCounts[1];
        gc.gen2Collections = endGcCounts.length > 2 ? endGcCounts[2] - startGcCounts[2] : 0;
        result.setGcMetrics(gc);
        
        // Hardware counters
        result.setHardwareCounters(aggregatedHW);
        
        // Confidence Interval (95%)
        result.setConfidenceInterval((long) ciLower, (long) ciUpper, marginOfErrorPercent);
        
        // Metadados de execução
        result.setAllMeasurements(finalMeasurements.stream().mapToLong(Long::longValue).toArray());
        result.setFilteredOutliers(outliersRemoved);
        result.setOutlierDetectionMethod(config.isFilterOutliers() ? config.getOutlierFilter().toString() : "None");
        result.setProcessIsolated(config.isEnableProcessIsolation());
        
        // ==================== INTEGRAR CONTEXTO DO SISTEMA ====================
        result.setSystemContext(systemContext);

        // Informações do warmup gravadas no resultado para rastreabilidade:
        // permite saber se o JIT estava estável quando as medições começaram.
        BenchmarkResult.WarmupInfo warmupInfo = new BenchmarkResult.WarmupInfo();
        warmupInfo.isStable = warmupResult.isStable();
        warmupInfo.iterationsExecuted = warmupResult.getIterationCount();
        warmupInfo.elapsedMs = warmupResult.getElapsedTime().toMillis();
        warmupInfo.finalCvPercent = warmupResult.getFinalCoefficientOfVariation();
        result.setWarmupInfo(warmupInfo);

        // Snapshot da configuração usada: garante que o resultado é reproduzível —
        // qualquer pessoa pode recriar o mesmo benchmark com os mesmos parâmetros.
        BenchmarkResult.ConfigSnapshot configSnapshot = new BenchmarkResult.ConfigSnapshot();
        configSnapshot.warmupIterations = config.getWarmupIterations();
        configSnapshot.measurementIterations = config.getMeasurementIterations();
        configSnapshot.outlierMethod = config.isFilterOutliers() ? config.getOutlierFilter().toString() : "NONE";
        configSnapshot.adaptiveWarmup = config.isAdaptiveWarmup();
        configSnapshot.forceGc = config.isForceGc();
        configSnapshot.targetCvPercent = config.getCvTargetPercent();
        result.setConfigSnapshot(configSnapshot);
        
        // ==================== FASE 8: DETECÇÃO DE ANOMALIAS ====================
        // Por que existe: mesmo após remover outliers pontuais (Fase 5), podem
        // existir problemas sistemáticos visíveis apenas ao analisar a sequência
        // completa de medições:
        //
        //   Drift temporal: medições que ficam progressivamente mais lentas, indicando
        //   throttling térmico (CPU reduzindo frequência por aquecimento) ou pressão
        //   crescente de memória.
        //
        //   Anomalias de GC: coletas muito frequentes ou de geração alta (Gen2),
        //   indicando que o código aloca muito mais memória do que o esperado.
        //
        //   Anomalias de CPU: uso inconsistente sugerindo trocas de contexto
        //   excessivas ou contenção de recursos compartilhados.
        //
        // Por que é importante: um CV% aparentemente bom pode esconder uma tendência
        // de degradação que tornaria o resultado não confiável. Esta fase é executada
        // dentro de um try/catch separado porque um erro aqui não invalida o resultado
        // de timing já coletado.
        if (config.isEnableAnomalyDetection()) {
            try {
                AnomalyDetection.FullAnomalyReport anomalyReport = AnomalyDetection.analyzeBenchmarkResult(
                    finalMeasurements.stream().mapToLong(Long::longValue).toArray(),
                    (int) gc.gen0Collections,
                    (int) gc.gen1Collections,
                    (int) gc.gen2Collections,
                    cpuPercent,
                    cpuUserDeltaMs,      // User time in ms (P1-001 patch)
                    0.0,                 // System time removed (FIX J-2: always 0, variable dropped)
                    wallClockMs,
                    processorCount
                );
                
                // Mapear resultados para BenchmarkResult
                result.setHasAnomalies(anomalyReport.hasAnomalies);
                result.setAnomalySeverity(anomalyReport.overallSeverity);
                result.setHasDrift(anomalyReport.driftAnalysis.hasDrift);
                result.setDriftType(anomalyReport.driftAnalysis.driftType);
                result.setDriftMagnitudePercent(anomalyReport.driftAnalysis.driftMagnitudePercent);
                result.setMannKendallScore(anomalyReport.driftAnalysis.mannKendallTau);
                result.setPearsonCorrelation(anomalyReport.driftAnalysis.rSquared);
                result.setMannKendallDetected(anomalyReport.driftAnalysis.mannKendallPValue < 0.05);
                result.setLinearRegressionDetected(anomalyReport.driftAnalysis.rSquared > 0.5);
                
                // Mapear GC anomalies
                if (anomalyReport.gcAnalysis.anomalies != null && anomalyReport.gcAnalysis.anomalies.length > 0) {
                    BenchmarkExport.GcAnomalyMetrics[] gcAnomalies = new BenchmarkExport.GcAnomalyMetrics[
                        anomalyReport.gcAnalysis.anomalies.length];
                    for (int i = 0; i < anomalyReport.gcAnalysis.anomalies.length; i++) {
                        BenchmarkExport.GcAnomalyMetrics anm = new BenchmarkExport.GcAnomalyMetrics();
                        anm.type = "GC_STORM";
                        anm.severity = anomalyReport.gcAnalysis.severity;
                        anm.description = anomalyReport.gcAnalysis.anomalies[i];
                        anm.affectedIterations = new int[0];
                        gcAnomalies[i] = anm;
                    }
                    result.setGcAnomalies(gcAnomalies);
                }
                
                // Mapear CPU anomalies
                if (anomalyReport.cpuAnalysis.anomalies != null && anomalyReport.cpuAnalysis.anomalies.length > 0) {
                    BenchmarkExport.CpuAnomalyMetrics[] cpuAnomalies = new BenchmarkExport.CpuAnomalyMetrics[
                        anomalyReport.cpuAnalysis.anomalies.length];
                    for (int i = 0; i < anomalyReport.cpuAnalysis.anomalies.length; i++) {
                        BenchmarkExport.CpuAnomalyMetrics anm = new BenchmarkExport.CpuAnomalyMetrics();
                        anm.type = "MULTI_CORE_USAGE";
                        anm.severity = anomalyReport.cpuAnalysis.severity;
                        anm.description = anomalyReport.cpuAnalysis.anomalies[i];
                        anm.cvPercent = cpuPercent;
                        cpuAnomalies[i] = anm;
                    }
                    result.setCpuAnomalies(cpuAnomalies);
                }
                
                result.setAnomalyReportSummary(anomalyReport.summary);
                
                if (verbose) {
                    System.err.println("[ANOMALY ANALYSIS] " + anomalyReport.overallSeverity + " - " + 
                        (anomalyReport.hasAnomalies ? "Anomalies detected" : "No anomalies"));
                }
            } catch (Exception ex) {
                if (verbose) {
                    System.err.println("[ANOMALY ANALYSIS] Error during analysis: " + ex.getMessage());
                }
            }
        }
        
        if (verbose) {
            System.err.printf("[RESULT] Mean: %.3f ms (CV: %.2f%%)%n",
                result.getMeanNs() / 1_000_000.0,
                result.getCvPercent());
        }

        return result;
    }
    
    /**
     * Obtém contagens de GC por geração — DETERMINISTIC (P2-001 Patch)
     * 
     * PROBLEMA ANTERIOR: 
     *   - Iterava sobre gcMxBeans em ordem não-determinística
     *   - Assumia índices 0,1,2 = Gen0,Gen1,Gen2 (ERRADO em G1GC, ZGC)
     *   - Resultava em métricas inconsistentes entre JVMs
     * 
     * SOLUÇÃO (P2-001):
     *   - Identifica cada bean por NOME (não por ordem)
     *   - Classifica como Young/Intermediate/Old generation
     *   - Retorna sempre [Gen0, Gen1, Gen2] deterministicamente
     *   - Funciona em Parallel, G1GC, ZGC, Shenandoah identicamente
     * 
     * Equivalente a: C# GC.CollectionCount(0), GC.CollectionCount(1), GC.CollectionCount(2)
     */
    private long[] getGcCounts() {
        long[] counts = new long[3]; // [Gen0, Gen1, Gen2]
        
        // PASSO 1: Classificar cada bean por nome
        long gen0Count = 0;
        long gen1Count = 0;
        long gen2Count = 0;
        
        for (GarbageCollectorMXBean bean : gcMxBeans) {
            String name = bean.getName().toLowerCase();
            long collectionCount = bean.getCollectionCount();
            
            if (verbose) {
                System.err.printf("[GC BEANS] Bean: '%s' → Collections: %d%n", 
                    bean.getName(), collectionCount);
            }
            
            // PASSO 2: Identificar geração por padrão de nome
            if (isYoungGenerationCollector(name)) {
                gen0Count = collectionCount;
                if (verbose) {
                    System.err.println("[GC BEANS]   ↳ Classified as GEN0 (Young)");
                }
            } else if (isOldGenerationCollector(name)) {
                gen2Count = collectionCount;
                if (verbose) {
                    System.err.println("[GC BEANS]   ↳ Classified as GEN2 (Old)");
                }
            } else if (isIntermediateGenerationCollector(name)) {
                gen1Count = collectionCount;
                if (verbose) {
                    System.err.println("[GC BEANS]   ↳ Classified as GEN1 (Intermediate)");
                }
            } else {
                if (verbose) {
                    System.err.println("[GC BEANS]   ↳ Not classified (skipped)");
                }
            }
        }
        
        // PASSO 3: Retornar em ordem determinística [Gen0, Gen1, Gen2]
        counts[0] = gen0Count;
        counts[1] = gen1Count;
        counts[2] = gen2Count;
        
        if (verbose) {
            System.err.printf("[GC BEANS] Summary: Gen0=%d, Gen1=%d, Gen2=%d%n", 
                gen0Count, gen1Count, gen2Count);
        }
        
        return counts;
    }
    
    /**
     * Identifica se um garbage collector é responsável por Young Generation (Gen0).
     * Padrões conhecidos:
     * - Parallel: "Parallel Scavenge"
     * - G1: "G1 Young Generation"
     * - CMS: "ParNew"
     * - ZGC/Shenandoah: single unified collector (considerado Gen0)
     */
    private boolean isYoungGenerationCollector(String name) {
        return name.contains("scavenge")      // Parallel Scavenge / Incremental Scavenge
            || name.contains("young")          // G1 Young Generation
            || name.contains("parnew")         // CMS ParNew
            || name.contains("copy")           // Some implementations
            || name.contains("zgc")            // ZGC (unified) — treat as Gen0
            || name.contains("shenandoah");    // Shenandoah (unified) — treat as Gen0
    }
    
    /**
     * Identifica se um garbage collector é responsável por Intermediate Generation.
     * Muito raro no Java moderno (mais comum em CMS/Parallel antigos).
     * Padrões conhecidos:
     * - Parallel: Geralmente "Parallel Old" faz Gen1+Gen2
     */
    private boolean isIntermediateGenerationCollector(String name) {
        return (name.contains("parallel") && name.contains("old") && name.contains("intermediate"))
            || (name.contains("mark sweep") && !name.contains("concurrent"));
    }
    
    /**
     * Identifica se um garbage collector é responsável por Old Generation (Gen2).
     * Padrões conhecidos:
     * - Parallel: "Parallel Old"
     * - G1: "G1 Old Generation"
     * - CMS: "Concurrent Mark Sweep" ou "CMS"
     * - G1: "G1 Mixed Generation" (coleta tanto Gen1 quanto Gen2)
     */
    private boolean isOldGenerationCollector(String name) {
        return (name.contains("parallel") && name.contains("old"))  // Parallel Old
            || (name.contains("psold"))                             // Shorthand
            || (name.contains("cms"))                               // CMS explicit
            || (name.contains("concurrent") && name.contains("sweep"))  // CMS full name
            || (name.contains("g1") && name.contains("old"))        // G1 Old Generation
            || (name.contains("g1") && name.contains("mixed"));     // G1 Mixed (handles tenure)
    }
    
    /**
     * Agrega métricas de hardware counters de múltiplas medições (igual C#).
     */
    private BenchmarkResult.HardwareCountersMetrics aggregateHardwareCounters(
            List<HardwareCountersCollector.HardwareCounters> snapshots) {
        
        BenchmarkResult.HardwareCountersMetrics result = new BenchmarkResult.HardwareCountersMetrics();
        
        // Propagar informações de status do coletor (igual C#)
        result.setNote(hardwareCounters.getStatusNote());
        result.setIsRunningAsAdmin(hardwareCounters.isRunningAsAdmin());
        result.setStatusFlags(hardwareCounters.getStatusFlags());
        
        if (snapshots.isEmpty()) {
            result.setAvailable(false);
            return result;
        }
        
        try {
            // Agregar ciclos, instruções e outros eventos
            long totalCycles = 0;
            long totalInstructions = 0;
            long totalCpuTime = 0;
            long totalUserTime = 0;
            // FIX-2: allocatedBytes agora é delta por operação (corrigido em collectDelta).
            // Acumular os deltas e depois dividir por count = média por operação isolada.
            long totalAllocatedBytes = 0;
            long totalPageFaults = 0;
            long totalContextSwitches = 0;
            // FIX-3: acumular contadores PMU que podem ser indisponíveis
            long totalCacheReferences = 0;
            long totalCacheMisses = 0;
            long totalBranchInstructions = 0;
            long totalBranchMisses = 0;

            for (HardwareCountersCollector.HardwareCounters hw : snapshots) {
                totalCycles += hw.getCycles();
                totalInstructions += hw.getInstructions();
                totalCpuTime += hw.getCpuTimeNanos();
                totalUserTime += hw.getUserTimeNanos();
                totalAllocatedBytes += hw.getAllocatedBytes();
                totalPageFaults += hw.getPageFaults();
                totalContextSwitches += hw.getContextSwitches();
                totalCacheReferences += hw.getCacheReferences();
                totalCacheMisses += hw.getCacheMisses();
                totalBranchInstructions += hw.getBranchInstructions();
                totalBranchMisses += hw.getBranchMisses();
            }

            // Calcular médias
            int count = snapshots.size();
            double avgCycles = (double) totalCycles / count;
            double avgInstructions = (double) totalInstructions / count;

            // Verificar disponibilidade via status flags
            int status = hardwareCounters.getStatusFlags();
            boolean cyclesAvailable = HardwareCounterStatus.hasFlag(status, HardwareCounterStatus.CPU_CYCLES_AVAILABLE)
                && avgCycles > 0;
            boolean instructionsAvailable = HardwareCounterStatus.hasFlag(status, HardwareCounterStatus.INSTRUCTIONS_AVAILABLE)
                && avgInstructions > 0;
            // FIX-3: verificar flags de cache, branch e context switches
            boolean cacheAvailable = HardwareCounterStatus.hasFlag(status, HardwareCounterStatus.CACHE_METRICS_AVAILABLE);
            boolean branchAvailable = HardwareCounterStatus.hasFlag(status, HardwareCounterStatus.BRANCH_METRICS_AVAILABLE);
            boolean ctxAvailable = HardwareCounterStatus.hasFlag(status, HardwareCounterStatus.CONTEXT_SWITCHES_AVAILABLE);

            // Calcular CPI e IPC
            Double cpi = (cyclesAvailable && instructionsAvailable && avgInstructions > 0)
                ? avgCycles / avgInstructions
                : null;
            Double ipc = (cyclesAvailable && instructionsAvailable && avgCycles > 0)
                ? avgInstructions / avgCycles
                : null;

            result.setAvailable(true);
            result.setCycles(cyclesAvailable ? (long) avgCycles : 0);
            result.setCyclesAvailable(cyclesAvailable);
            result.setInstructions(instructionsAvailable ? (long) avgInstructions : 0);
            result.setInstructionsAvailable(instructionsAvailable);
            if (cpi != null) result.setCyclesPerInstruction(cpi);
            if (ipc != null) result.setInstructionsPerCycle(ipc);
            result.setCpuTimeNanos(totalCpuTime / count);
            result.setUserTimeNanos(totalUserTime / count);
            // FIX-2: média por operação (não acumulado)
            result.setAllocatedBytes(totalAllocatedBytes / count);
            result.setPageFaults(totalPageFaults / count);

            // FIX-3: retornar null quando indisponível; zero real != zero por falta de permissão
            if (cacheAvailable) {
                result.setCacheReferences(totalCacheReferences / count);
                result.setCacheMisses(totalCacheMisses / count);
                result.setCacheReferencesAvailable(true);
                result.setCacheMissesAvailable(true);
                if (totalCacheReferences > 0) {
                    result.setCacheMissRate((double) totalCacheMisses / totalCacheReferences);
                }
            } else {
                result.setCacheReferences(null);
                result.setCacheMisses(null);
                result.setCacheReferencesAvailable(false);
                result.setCacheMissesAvailable(false);
            }

            if (branchAvailable) {
                result.setBranchInstructions(totalBranchInstructions / count);
                result.setBranchMisses(totalBranchMisses / count);
                result.setBranchInstructionsAvailable(true);
                result.setBranchMissesAvailable(true);
                if (totalBranchInstructions > 0) {
                    result.setBranchMispredictionRate((double) totalBranchMisses / totalBranchInstructions);
                }
            } else {
                result.setBranchInstructions(null);
                result.setBranchMisses(null);
                result.setBranchInstructionsAvailable(false);
                result.setBranchMissesAvailable(false);
            }

            if (ctxAvailable) {
                result.setContextSwitches(totalContextSwitches / count);
                result.setContextSwitchesAvailable(true);
            } else {
                result.setContextSwitches(null);
                result.setContextSwitchesAvailable(false);
            }

            // FIX-4: cpuTimePercent não é definido em hardwareCounters — fonte única é cpu.cpuPercent.
            // O método setCpuTimePercent é @Deprecated e ignora o valor (sempre null).

            // Linux: user/system times
            result.setLinuxCpuUser(totalUserTime / count);
            result.setLinuxCpuSystem((totalCpuTime - totalUserTime) / count);
            
        } catch (Exception ex) {
            result.setAvailable(false);
        }
        
        return result;
    }
    
    /**
     * Gets Resident Set Size (RSS) in bytes — C# parity (process.WorkingSet64).
     * P1-002 Patch: Memory Metrics Expansion
     * 
     * - Linux: Parse /proc/self/status for "VmRSS:" field (in kilobytes)
     * - Windows: Parse /proc/self/statm (2nd field is RSS in pages × 4096)
     * - macOS: Return 0 (not easily available without native code)
     */
    private long getRssBytes() {
        String os = System.getProperty("os.name").toLowerCase();
        
        if (os.contains("linux")) {
            // Try /proc/self/status first (more reliable)
            long rss = readRssFromProcStatus();
            if (rss > 0) return rss;
            
            // Fallback to /proc/self/statm if status fails
            return readRssFromProcStatm();
        } else if (os.contains("win")) {
            // Windows doesn't have /proc filesystem, return 0 (limitation)
            if (verbose) {
                System.err.println("[MEMORY] RSS collection not available on Windows");
            }
            return 0;
        } else {
            // macOS and other OSes
            if (verbose) {
                System.err.println("[MEMORY] RSS collection not available on " + os);
            }
            return 0;
        }
    }
    
    /**
     * Reads RSS from /proc/self/status (Linux).
     * Format: "VmRSS:         12345 kB"
     * Returns value in bytes.
     * 
     * P2-002 Fix: Added Math.multiplyExact() to prevent overflow.
     */
    private long readRssFromProcStatus() {
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.FileReader("/proc/self/status"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("VmRSS:")) {
                    String[] parts = line.split("\\s+");
                    // Format: "VmRSS:" [spaces] "12345" "kB"
                    if (parts.length >= 2) {
                        try {
                            long kiloBytes = Long.parseLong(parts[1]);
                            return Math.multiplyExact(kiloBytes, 1024);  // Prevent overflow
                        } catch (ArithmeticException ex) {
                            if (verbose) {
                                System.err.println("[MEMORY] Arithmetic overflow converting VmRSS: " + ex.getMessage());
                            }
                            return 0;
                        } catch (NumberFormatException ex) {
                            if (verbose) {
                                System.err.println("[MEMORY] Invalid VmRSS value: " + parts[1]);
                            }
                            return 0;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            if (verbose) {
                System.err.println("[MEMORY] Error reading /proc/self/status: " + ex.getMessage());
            }
        }
        return 0;
    }
    
    /**
     * Reads RSS from /proc/self/statm (Linux fallback).
     * Format (space-separated fields): total_pages resident_pages shared_pages ...
     * Field 1 = resident_pages (RSS in pages). Convert to bytes: pages × 4096.
     * 
     * FIXED P2-002: Was reading field[0] (total pages) instead of field[1] (resident pages).
     */
    private long readRssFromProcStatm() {
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.FileReader("/proc/self/statm"))) {
            String line = br.readLine();
            if (line != null) {
                String[] fields = line.split(" ");
                if (fields.length > 1) {  // Ensure we have at least 2 fields
                    long residentPages = Long.parseLong(fields[1]);  // Field 1 = resident pages
                    return Math.multiplyExact(residentPages, 4096);  // Prevent overflow
                }
            }
        } catch (ArithmeticException ex) {
            if (verbose) {
                System.err.println("[MEMORY] Arithmetic overflow reading /proc/self/statm: " + ex.getMessage());
            }
        } catch (Exception ex) {
            if (verbose) {
                System.err.println("[MEMORY] Error reading /proc/self/statm: " + ex.getMessage());
            }
        }
        return 0;
    }
    
    /**
     * Gets Private Memory in bytes — C# parity (process.PrivateMemorySize64).
     * P1-002 Patch: Memory Metrics Expansion
     * P2-002 Fix: Corrected to return 0 (honest about Java limitations)
     * 
     * JAVA LIMITATION: Java has no direct API for private memory (non-shared pages).
     * The JVM doesn't expose this metric like C# Process.PrivateMemorySize64 does.
     * 
     * - Linux: No API (would need SmapPss parsing from /proc/self/smaps)
     * - Windows: Not available (no JNI access to Windows APIs)
     * - macOS: Not available
     * 
     * Returns 0 explicitly to match C# behavior on unsupported platforms.
     * This ensures metric names are consistent, but values differ by platform.
     */
    private long getPrivateMemoryBytes() {
        String os = System.getProperty("os.name").toLowerCase();
        
        if (verbose) {
            // Log once per call to help debugging in verbose mode
            if (os.contains("linux")) {
                System.err.println("[MEMORY] PrivateMemory unavailable on Java (no API equivalent to C# PrivateMemorySize64)");
            }
        }
        
        // Return 0 on all platforms (honest about limitation)
        return 0;
    }
    
    /**
     * Gets Paged Memory in bytes — C# parity (process.PagedMemorySize64).
     * P1-002 Patch: Memory Metrics Expansion
     * 
     * - Linux: Parse /proc/self/status for "VmSwap:" (memory swapped to disk)
     * - Windows: Not available, return 0
     * - macOS: Not available, return 0
     * 
     * NOTE: VmSwap is only available on Linux with certain kernel versions.
     * Returns 0 if not available or kernel doesn't support it.
     */
    private long getPagedMemoryBytes() {
        String os = System.getProperty("os.name").toLowerCase();
        
        if (os.contains("linux")) {
            return readPagedMemoryFromProcStatus();
        } else {
            // Windows/macOS: Not available
            if (verbose && !os.contains("win") && !os.contains("mac")) {
                System.err.println("[MEMORY] PagedMemory collection not available on " + os);
            }
            return 0;
        }
    }
    
    /**
     * Reads swap memory from /proc/self/status (Linux).
     * Format: "VmSwap:        12345 kB" (only on kernel 3.13+)
     * Returns value in bytes. Returns 0 if field not found or parsing fails.
     * 
     * P2-002 Fix: Added Math.multiplyExact() to prevent overflow.
     */
    private long readPagedMemoryFromProcStatus() {
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.FileReader("/proc/self/status"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("VmSwap:")) {
                    String[] parts = line.split("\\s+");
                    if (parts.length >= 2) {
                        try {
                            long kiloBytes = Long.parseLong(parts[1]);
                            return Math.multiplyExact(kiloBytes, 1024);  // Prevent overflow
                        } catch (ArithmeticException ex) {
                            if (verbose) {
                                System.err.println("[MEMORY] Arithmetic overflow converting VmSwap: " + ex.getMessage());
                            }
                            return 0;
                        } catch (NumberFormatException ex) {
                            if (verbose) {
                                System.err.println("[MEMORY] Invalid VmSwap value: " + parts[1]);
                            }
                            return 0;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            if (verbose) {
                System.err.println("[MEMORY] Note: VmSwap not available (older kernel): " + ex.getMessage());
            }
        }
        // VmSwap not available (older kernel or different OS) — return 0
        return 0;
    }
}
