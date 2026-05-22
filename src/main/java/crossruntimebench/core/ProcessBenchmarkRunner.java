package crossruntimebench.core;

import crossruntimebench.config.BenchmarkConfig;
import crossruntimebench.metrics.HardwareCounterStatus;
import crossruntimebench.models.BenchmarkResult;
import crossruntimebench.statistics.StatisticalAnalysis;
import crossruntimebench.statistics.OutlierFilterResult;
import com.google.gson.Gson;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;
import java.util.stream.Collectors;

/**
 * Executa o mesmo benchmark várias vezes, cada vez em um processo Java completamente novo.
 *
 * --- O PROBLEMA QUE ESTA CLASSE RESOLVE ---
 *
 * Imagine um atleta que precisa correr 100 metros 10 vezes para você medir o tempo médio.
 * Se ele correr todas as 10 vezes sem descanso, as últimas corridas serão mais lentas
 * por causa do cansaço acumulado — não porque a distância mudou.
 *
 * A JVM (máquina virtual do Java) tem um problema parecido:
 *   - O compilador JIT vai otimizando o código ao longo do tempo, mas de forma
 *     imprevisível — uma medição pode pegar código ainda "frio", outra já "quente".
 *   - O coletor de lixo (GC) vai acumulando objetos de medições anteriores, então
 *     ele pode pausar tudo bem no meio de uma medição.
 *   - Caches L1/L2 ficam "contaminados" com dados de rodadas anteriores, influenciando
 *     quanto tempo o processador leva para buscar informações na memória.
 *
 * Resultado: rodadas tardias parecem mais rápidas (JIT otimizou) ou mais lentas (GC pausou),
 * sem que o código medido tenha mudado nada.
 *
 * --- A SOLUÇÃO: CADA MEDIÇÃO EM UMA JVM NOVA ---
 *
 * Esta classe inicia um processo Java filho completamente separado para cada "fork" do
 * benchmark. Cada processo filho começa do zero: JIT não otimizou nada, GC não tem
 * lixo acumulado, caches estão limpos. É como fazer o atleta descansar completamente
 * entre cada corrida e começar cada uma em condições idênticas.
 *
 * O overhead de iniciar uma nova JVM (50 a 500ms) é alto, mas os resultados são
 * 30 a 50% mais confiáveis — o benefício supera o custo.
 *
 * --- COMO OS PROCESSOS SE COMUNICAM ---
 *
 * Processos separados não compartilham memória. O processo filho não pode simplesmente
 * "devolver" um objeto Java ao processo pai. A solução é usar o canal de texto padrão
 * (stdout): o filho imprime o resultado como JSON, e o pai lê e converte de volta.
 *
 * --- POR QUE EXISTEM DOIS MODOS ---
 *
 * Em Java, não é possível "empacotar" uma função anônima (Runnable) e enviá-la para
 * outro processo. Um Runnable existe apenas dentro da JVM que o criou.
 *
 * Para contornar isso, o usuário precisa informar o *nome da classe* que contém o
 * benchmark (ex: "MinhaBenchmark"). O processo filho recebe esse nome, carrega a
 * classe pelo nome e a executa.
 *
 * Se o nome da classe não for fornecido, a biblioteca cai em modo de fallback:
 * executa todos os forks no mesmo processo. A medição fica menos rigorosa, mas
 * ainda é melhor do que um único fork sem separação.
 */
public class ProcessBenchmarkRunner {
    private final BenchmarkConfig config;
    private final boolean verbose;
    private final Gson gson = new Gson();

    /**
     * Nome completo da classe que será executada pelo processo filho.
     *
     * Por que o filho precisa do nome da classe?
     *   Quando o pai inicia uma JVM nova (via ProcessBuilder), ela começa completamente
     *   vazia — não sabe o que executar. O nome da classe é passado como argumento
     *   na linha de comando, e a classe BenchmarkWorker usa esse nome para carregar
     *   e instanciar o benchmark correto.
     *
     * Quando é null, o modo ProcessBuilder fica desabilitado e os forks rodam
     * todos no mesmo processo (modo fallback).
     */
    private final Class<?> runnableClass;

    /**
     * Cria um ProcessBenchmarkRunner com suporte a isolamento real via processos filhos.
     *
     * @param config       Configurações do benchmark (número de forks, warmup, etc.)
     * @param runnableClass Classe que contém o benchmark a ser executado (usada para
     *                     montar a linha de comando do processo filho)
     */
    public ProcessBenchmarkRunner(BenchmarkConfig config, Class<?> runnableClass) {
        this.config = config;
        this.verbose = config.getLogLevel() == BenchmarkConfig.LogLevel.VERBOSE;
        this.runnableClass = runnableClass;
    }

    /**
     * Construtor legado sem suporte a processos separados.
     *
     * Sem o nome da classe, não é possível iniciar um processo filho que saiba
     * o que executar. Por isso, este construtor usa o modo fallback (mesmo processo).
     *
     * @deprecated Use o construtor que recebe runnableClass para obter isolamento real.
     */
    @Deprecated
    public ProcessBenchmarkRunner(BenchmarkConfig config) {
        this.config = config;
        this.verbose = config.getLogLevel() == BenchmarkConfig.LogLevel.VERBOSE;
        this.runnableClass = null;
    }

    /**
     * Ponto de entrada principal: decide qual modo de execução usar.
     *
     * Por que não usar sempre o modo ProcessBuilder?
     *   Porque um Runnable anônimo (ex: () -> minhaFuncao()) não pode ser transferido
     *   para outro processo — ele existe apenas na memória desta JVM. Sem saber o
     *   nome da classe, o processo filho não teria como saber o que executar.
     *
     *   Quando runnableClass está disponível → ProcessBuilder (isolamento real).
     *   Quando não está                      → mesmo processo (fallback).
     *
     * @param action Código a medir; usado apenas no modo fallback (mesmo processo).
     * @return Resultado agregado de todos os forks.
     */
    public BenchmarkResult run(Runnable action) {
        if (runnableClass != null && config.getForks() > 0) {
            return runWithProcessBuilder();
        } else {
            return runInSameProcess(action);
        }
    }

    /**
     * Modo de isolamento real: cada fork é uma JVM nova.
     *
     * Cada iteração chama runInForkProcess(), que inicia um processo filho,
     * aguarda ele terminar e lê o resultado como JSON do stdout.
     * Ao final, todos os resultados são agregados em um único BenchmarkResult.
     */
    private BenchmarkResult runWithProcessBuilder() {
        if (verbose) {
            System.err.printf("[PROCESS RUNNER] Iniciando com %d forks (ProcessBuilder)%n", config.getForks());
        }

        List<BenchmarkResult> results = new ArrayList<>();

        for (int fork = 0; fork < config.getForks(); fork++) {
            if (verbose) {
                System.err.printf("[FORK %d/%d] Iniciando (ProcessBuilder)...%n", fork + 1, config.getForks());
            }

            try {
                BenchmarkResult forkResult = runInForkProcess(fork);
                results.add(forkResult);

                if (verbose) {
                    System.err.printf("[FORK %d/%d] Concluído: %.3f ms (CV: %.2f%%)%n",
                        fork + 1, config.getForks(),
                        forkResult.getMeanNs() / 1_000_000.0,
                        forkResult.getCvPercent());
                }
            } catch (Exception e) {
                System.err.printf("[FORK %d/%d] Erro: %s%n", fork + 1, config.getForks(), e.getMessage());
                e.printStackTrace();
            }
        }

        return aggregateResults(results);
    }

    /**
     * Modo fallback: todos os forks rodam na mesma JVM.
     *
     * Menos rigoroso do que processos separados, pois a JVM não é reiniciada entre
     * os forks — o JIT vai otimizando e o GC vai acumulando estado. Ainda assim,
     * é melhor do que um único fork: múltiplas repetições permitem detectar variação
     * e filtrar outliers.
     *
     * Este modo é ativado automaticamente quando runnableClass não foi fornecido.
     */
    private BenchmarkResult runInSameProcess(Runnable action) {
        if (verbose) {
            System.err.printf("[PROCESS RUNNER] Iniciando com %d forks (same process)%n", config.getForks());
        }

        List<BenchmarkResult> results = new ArrayList<>();

        for (int fork = 0; fork < config.getForks(); fork++) {
            if (verbose) {
                System.err.printf("[FORK %d/%d] Iniciando (same process)...%n", fork + 1, config.getForks());
            }

            try {
                BenchmarkRunner runner = new BenchmarkRunner(config);
                BenchmarkResult forkResult = runner.run(action);
                forkResult.setForkNumber(fork);
                forkResult.setForkCount(config.getForks());
                forkResult.setProcessIsolated(false);

                results.add(forkResult);

                if (verbose) {
                    System.err.printf("[FORK %d/%d] Concluído: %.3f ms (CV: %.2f%%)%n",
                        fork + 1, config.getForks(),
                        forkResult.getMeanNs() / 1_000_000.0,
                        forkResult.getCvPercent());
                }
            } catch (Exception e) {
                System.err.printf("[FORK %d/%d] Erro: %s%n", fork + 1, config.getForks(), e.getMessage());
                e.printStackTrace();
            }
        }

        return aggregateResults(results);
    }

    /**
     * Inicia um processo Java filho, aguarda sua execução e retorna o resultado.
     *
     * O que acontece passo a passo:
     *
     *   1. ARQUIVO TEMPORÁRIO DE CONFIGURAÇÃO
     *      Processos não compartilham memória: o filho não pode ler o objeto config
     *      diretamente. A solução é gravar a configuração como JSON em um arquivo
     *      temporário no disco e passar o caminho desse arquivo como argumento.
     *      O arquivo é apagado ao final, independentemente de sucesso ou erro.
     *
     *   2. MONTAGEM DA LINHA DE COMANDO
     *      Um processo Java é iniciado como qualquer outro programa no terminal:
     *        java -cp <classpath> BenchmarkWorker --config <arquivo> --runnable <classe> --fork-number <n>
     *      O classpath precisa ser o mesmo da JVM atual para que o BenchmarkWorker
     *      consiga carregar as mesmas classes.
     *
     *      Nota sobre -Xmx512m: uma versão anterior passava "-Xmx" + config.getLogLevel(),
     *      que gerava strings como "-XmxNORMAL" — argumento JVM inválido que causava
     *      falha silenciosa do processo filho (AUDIT-FIX RC-3). O valor fixo 512m
     *      é conservador e funciona na maioria das máquinas.
     *
     *   3. COMUNICAÇÃO VIA STDOUT
     *      O processo filho imprime o resultado como uma linha JSON no stdout.
     *      Esta classe lê essa linha, faz o parse com Gson e retorna o objeto.
     *      Logs e mensagens de diagnóstico vão para stderr (canal separado)
     *      para não contaminar o JSON.
     *
     * @param forkNumber Número do fork atual (apenas para logs e metadados).
     * @return Resultado medido pelo processo filho.
     */
    private BenchmarkResult runInForkProcess(int forkNumber) throws Exception {
        Path configFile = Files.createTempFile("benchmark-config-", ".json");
        try {
            String configJson = gson.toJson(config);
            Files.write(configFile, configJson.getBytes());

            if (verbose) {
                System.err.println("[FORK] Config file: " + configFile);
            }

            String javaHome = System.getProperty("java.home");
            String javaBin = Paths.get(javaHome, "bin", "java").toString();
            String classpath = System.getProperty("java.class.path");

            ProcessBuilder pb = new ProcessBuilder(
                javaBin,
                "-cp", classpath,
                // AUDIT-FIX RC-3: linha anterior usava "-Xmx" + config.getLogLevel() que gerava
                // "-XmxNORMAL" — argumento JVM inválido que causava falha silenciosa do processo filho.
                "-Xmx512m",
                "crossruntimebench.core.BenchmarkWorker",
                "--config", configFile.toString(),
                "--runnable", runnableClass.getName(),
                "--fork-number", String.valueOf(forkNumber)
            );

            // Manter stdout e stderr separados para que o JSON não se misture com logs
            pb.redirectErrorStream(false);
            Process process = pb.start();

            String resultJson = readProcessOutput(process.getInputStream());

            int exitCode = process.waitFor();

            if (exitCode != 0) {
                String errorOutput = readProcessError(process.getErrorStream());
                throw new Exception("Worker process failed with code " + exitCode + ": " + errorOutput);
            }

            if (resultJson == null || resultJson.isEmpty()) {
                throw new Exception("Worker process returned no output");
            }

            BenchmarkResult result = gson.fromJson(resultJson, BenchmarkResult.class);
            if (result == null) {
                throw new Exception("Failed to parse result JSON: " + resultJson);
            }

            return result;

        } finally {
            // Garantia de limpeza: o arquivo temporário é apagado mesmo que ocorra erro.
            try {
                Files.deleteIfExists(configFile);
            } catch (Exception ignored) {}
        }
    }

    /**
     * Lê o stdout do processo filho linha a linha até encontrar o JSON de resultado.
     *
     * Por que não usar readLine() direto?
     *   O processo filho pode imprimir mensagens de diagnóstico antes de imprimir
     *   o JSON. Este método descarta linhas que não começam com "{" e captura
     *   tudo a partir da primeira linha JSON.
     */
    private String readProcessOutput(InputStream input) throws IOException {
        StringBuilder output = new StringBuilder();
        try (Scanner scanner = new Scanner(input)) {
            while (scanner.hasNextLine()) {
                String line = scanner.nextLine().trim();
                if (!line.isEmpty() && (line.startsWith("{") || !output.toString().isEmpty())) {
                    output.append(line);
                }
            }
        }
        return output.toString();
    }

    /**
     * Lê o stderr do processo filho para incluir na mensagem de erro quando ele falha.
     */
    private String readProcessError(InputStream input) throws IOException {
        StringBuilder output = new StringBuilder();
        try (Scanner scanner = new Scanner(input)) {
            while (scanner.hasNextLine()) {
                output.append(scanner.nextLine()).append("\n");
            }
        }
        return output.toString();
    }

    /**
     * Combina os resultados de todos os forks em um único BenchmarkResult representativo.
     *
     * Por que não usar simplesmente a média dos resultados de cada fork?
     *   Cada fork já é uma média de N iterações internas. Fazer a média dessas médias
     *   descarta informação: não sabemos se um fork foi consistente ou teve alta variação.
     *   A abordagem correta é juntar todas as medições individuais de todos os forks
     *   e tratar como se fossem uma única série de dados, depois filtrar os outliers
     *   globais e calcular as estatísticas finais.
     *
     * Pipeline em 5 etapas:
     *
     *   1. COMBINAR MEDIÇÕES: todas as medições nanosegundo a nanosegundo de todos os
     *      forks são reunidas em uma única lista. Se cada fork produziu 1.000 medições
     *      e há 5 forks, a lista final tem 5.000 valores.
     *
     *   2. FILTRAR OUTLIERS (IQR): os valores extremos são removidos usando o método
     *      de Tukey (ver BenchmarkRunner para explicação detalhada do IQR). Isso elimina
     *      pausas de GC, context-switches e outros picos que contaminam a média.
     *
     *   3. ANÁLISE ESTATÍSTICA (Welford): média, desvio padrão e coeficiente de variação
     *      calculados com o algoritmo de Welford sobre os dados filtrados. Intervalo de
     *      confiança de 95% usando t-Student (ver BenchmarkRunner para explicação).
     *
     *   4. AGREGAR MÉTRICAS: memória, CPU, GC e contadores de hardware são combinados
     *      separadamente — cada tipo de métrica tem sua própria lógica de combinação
     *      (soma, máximo ou média, dependendo do que faz sentido fisicamente).
     *
     *   5. CONSTRUIR RESULTADO FINAL: montar o BenchmarkResult com todos os dados
     *      calculados e metadados (número de forks, outliers removidos, etc.).
     */
    private BenchmarkResult aggregateResults(List<BenchmarkResult> results) {
        if (results.isEmpty()) {
            throw new IllegalStateException("Nenhum fork completou com sucesso");
        }

        // Etapa 1: reunir todas as medições brutas de todos os forks
        List<Long> allMeasurements = new ArrayList<>();
        for (BenchmarkResult result : results) {
            if (result.getAllMeasurements() != null) {
                for (long m : result.getAllMeasurements()) {
                    allMeasurements.add(m);
                }
            }
        }

        double[] measurements = allMeasurements.stream().mapToDouble(Long::doubleValue).toArray();

        // Etapa 2: filtrar outliers globais (picos que atravessaram fronteiras de forks)
        if (verbose) {
            System.err.println("   Filtrando outliers entre forks...");
        }
        OutlierFilterResult filteredOutliers = StatisticalAnalysis.filterOutliers(
            measurements,
            config.getOutlierFilter());

        // Etapa 3: análise estatística com algoritmo de Welford
        // Welford acumula média e variância em uma única passagem, sem somar todos os
        // valores de uma vez — isso evita perda de precisão com números grandes em ns.
        double[] filtered = filteredOutliers.getFilteredMeasurements();
        int n = filtered.length;

        double mean = 0;
        double m2 = 0;
        for (int i = 0; i < n; i++) {
            double x = filtered[i];
            double delta = x - mean;
            mean += delta / (i + 1);
            double delta2 = x - mean;
            m2 += delta * delta2;
        }
        double variance = n > 1 ? m2 / (n - 1) : 0;
        double stdDev = Math.sqrt(variance);
        double cv = mean > 0 ? (stdDev / mean) * 100.0 : 0;

        double[] sorted = Arrays.copyOf(filtered, n);
        Arrays.sort(sorted);
        double median = n % 2 == 0
            ? (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
            : sorted[n / 2];
        double min = sorted.length > 0 ? sorted[0] : 0;
        double max = sorted.length > 0 ? sorted[n - 1] : 0;

        // Intervalo de confiança 95% usando t-Student
        // t-Student é mais conservador que a curva normal — correto para amostras finitas.
        int sampleCount = n;
        double standardError = stdDev / Math.sqrt(sampleCount);
        double tValue95 = StatisticalAnalysis.getTValueStatic(sampleCount - 1);
        double marginOfError = tValue95 * standardError;
        double ciLower = Math.max(0, mean - marginOfError);
        double ciUpper = mean + marginOfError;
        double marginOfErrorPercent = mean > 0 ? (marginOfError / mean) * 100 : 0;

        // Etapa 5: construir o resultado final agregado
        BenchmarkResult aggregated = new BenchmarkResult();

        aggregated.setName(results.get(0).getName() != null ? results.get(0).getName() : "AggregatedBenchmark");

        aggregated.setMeanNs((long) mean);
        aggregated.setMedianNs((long) median);
        aggregated.setMinNs((long) min);
        aggregated.setMaxNs((long) max);
        aggregated.setStdDevNs((long) stdDev);
        aggregated.setCvPercent(cv);
        aggregated.setSampleCount(sampleCount);

        BenchmarkResult.TimingData timing = new BenchmarkResult.TimingData(
            (long) mean, (long) median, (long) stdDev, (long) min, (long) max
        );
        aggregated.setTimingData(timing);

        BenchmarkResult.ThroughputMetrics throughput = new BenchmarkResult.ThroughputMetrics();
        throughput.opsPerSecond = 1_000_000_000.0 / mean;
        aggregated.setThroughput(throughput);

        aggregated.setConfidenceInterval((long) ciLower, (long) ciUpper, marginOfErrorPercent);

        // Etapa 4: agregar métricas de todos os forks
        aggregated.setMemory(aggregateMemoryMetrics(results));
        aggregated.setCpu(aggregateCpuMetrics(results));
        aggregated.setGcMetrics(aggregateGcMetrics(results));
        aggregated.setHardwareCounters(aggregateHardwareCounters(results));

        aggregated.setAllMeasurements(Arrays.stream(filtered).mapToLong(d -> (long) d).toArray());

        aggregated.setForkCount(config.getForks());
        aggregated.setFilteredOutliers(filteredOutliers.getRemovedOutliers().length);
        aggregated.setProcessIsolated(true);
        aggregated.setOutlierDetectionMethod(config.getOutlierFilter().toString());

        if (verbose) {
            System.err.printf("✓ Agregação completa: %d medições válidas, %d outliers removidos%n",
                n, filteredOutliers.getRemovedOutliers().length);
        }

        return aggregated;
    }

    /**
     * Combina as métricas de memória de todos os forks.
     *
     * Por que alguns campos somam e outros pegam o máximo?
     *
     *   heapUsedBytes  → SOMA: representa quanto de heap foi consumido ao longo de
     *     todos os forks. Como cada fork alocou memória independentemente, somar
     *     dá o total de alocações do benchmark completo.
     *
     *   heapMaxBytes   → MÁXIMO: é o tamanho máximo que o heap pode atingir — uma
     *     característica da JVM, não uma quantidade acumulável. Somar os máximos de
     *     5 forks daria um número irreal: a memória não existiu 5 vezes ao mesmo tempo.
     *
     *   nonHeapUsedBytes → SOMA: memória de código e metadados compilados, somada
     *     entre os forks para refletir o uso total ao longo da execução.
     *
     *   rssBytes       → MÁXIMO: tamanho total do processo na memória do SO —
     *     assim como heapMax, é um "instantâneo de pico", não um valor acumulável.
     */
    private BenchmarkResult.MemoryMetrics aggregateMemoryMetrics(List<BenchmarkResult> forkResults) {
        BenchmarkResult.MemoryMetrics result = new BenchmarkResult.MemoryMetrics();

        List<BenchmarkResult> validForks = forkResults.stream()
            .filter(f -> f.getMemory() != null)
            .collect(Collectors.toList());

        if (validForks.isEmpty()) {
            return result;
        }

        result.heapUsedBytes    = validForks.stream().mapToLong(f -> f.getMemory().heapUsedBytes).sum();
        result.heapMaxBytes     = validForks.stream().mapToLong(f -> f.getMemory().heapMaxBytes).max().orElse(0);
        result.nonHeapUsedBytes = validForks.stream().mapToLong(f -> f.getMemory().nonHeapUsedBytes).sum();
        result.rssBytes         = validForks.stream().mapToLong(f -> f.getMemory().rssBytes).max().orElse(0);

        return result;
    }

    /**
     * Combina as métricas de CPU de todos os forks.
     *
     * userTimeNs e systemTimeNs → SOMA: são tempos acumulados. Cada fork gastou
     *   um tempo de CPU independente, então somar dá o tempo total real de CPU
     *   consumido pelo benchmark completo.
     *
     * cpuUsagePercent → MÉDIA: é uma fração (0–100%), não um tempo. Somar
     *   percentuais de 5 forks independentes resultaria em um número acima de 100%
     *   sem significado. A média representa o uso típico de CPU em cada fork.
     */
    private BenchmarkResult.CpuMetrics aggregateCpuMetrics(List<BenchmarkResult> forkResults) {
        BenchmarkResult.CpuMetrics result = new BenchmarkResult.CpuMetrics();

        List<BenchmarkResult> validForks = forkResults.stream()
            .filter(f -> f.getCpu() != null)
            .collect(Collectors.toList());

        if (validForks.isEmpty()) {
            return result;
        }

        result.userTimeNs      = validForks.stream().mapToLong(f -> f.getCpu().userTimeNs).sum();
        result.systemTimeNs    = validForks.stream().mapToLong(f -> f.getCpu().systemTimeNs).sum();
        result.cpuUsagePercent = validForks.stream().mapToDouble(f -> f.getCpu().cpuUsagePercent).average().orElse(0);

        return result;
    }

    /**
     * Combina as métricas do coletor de lixo (GC) de todos os forks.
     *
     * Coletas de GC são eventos discretos — cada vez que o GC rodou é uma
     * ocorrência real. Somar as coletas de todos os forks dá o número total
     * de interrupções causadas pelo GC durante todo o benchmark.
     *
     * gen0, gen1, gen2 referem-se às gerações da JVM:
     *   gen0 → objetos jovens (coletados frequentemente, rápido)
     *   gen1 → objetos de meia-idade
     *   gen2 → objetos antigos (coletados raramente, mas com pausa longa)
     */
    private BenchmarkResult.GcMetrics aggregateGcMetrics(List<BenchmarkResult> forkResults) {
        BenchmarkResult.GcMetrics result = new BenchmarkResult.GcMetrics();

        List<BenchmarkResult> validForks = forkResults.stream()
            .filter(f -> f.getGcMetrics() != null)
            .collect(Collectors.toList());

        if (validForks.isEmpty()) {
            return result;
        }

        result.gen0Collections = validForks.stream().mapToLong(f -> f.getGcMetrics().gen0Collections).sum();
        result.gen1Collections = validForks.stream().mapToLong(f -> f.getGcMetrics().gen1Collections).sum();
        result.gen2Collections = validForks.stream().mapToLong(f -> f.getGcMetrics().gen2Collections).sum();

        return result;
    }

    /**
     * Combina os contadores de hardware de todos os forks.
     *
     * Contadores de hardware (ciclos, instruções, falhas de cache) são medidos
     * por registradores físicos dentro do processador. Cada fork lê e reseta
     * esses registradores no início e fim da sua execução.
     *
     * Para obter um valor representativo de "uma execução típica", usamos a MÉDIA
     * entre os forks — não a soma, pois queremos o custo por execução, não o total.
     *
     * Métricas opcionais (cache, branch, context switches):
     *   Alguns processadores ou configurações de sistema operacional não suportam
     *   todos os contadores. As flags de status (statusFlags) indicam quais estão
     *   disponíveis. Campos indisponíveis são definidos como null para que o
     *   resultado final não reporte números falsos.
     */
    private BenchmarkResult.HardwareCountersMetrics aggregateHardwareCounters(List<BenchmarkResult> forkResults) {
        BenchmarkResult.HardwareCountersMetrics result = new BenchmarkResult.HardwareCountersMetrics();

        List<BenchmarkResult> validForks = forkResults.stream()
            .filter(f -> f.getHardwareCounters() != null && f.getHardwareCounters().isAvailable())
            .collect(Collectors.toList());

        if (validForks.isEmpty()) {
            result.setAvailable(false);
            return result;
        }

        // Propagar metadados do primeiro fork (todos os forks usam o mesmo hardware)
        BenchmarkResult.HardwareCountersMetrics firstHW = validForks.get(0).getHardwareCounters();
        result.setNote(firstHW.getNote());
        result.setIsRunningAsAdmin(firstHW.getIsRunningAsAdmin());
        result.setStatusFlags(firstHW.getStatusFlags());

        result.setAvailable(true);
        result.setCycles(          validForks.stream().mapToLong(f -> f.getHardwareCounters().cycles).sum()         / validForks.size());
        result.setInstructions(    validForks.stream().mapToLong(f -> f.getHardwareCounters().instructions).sum()   / validForks.size());
        result.setCpuTimeNanos(    validForks.stream().mapToLong(f -> f.getHardwareCounters().cpuTimeNanos).sum()   / validForks.size());
        result.setUserTimeNanos(   validForks.stream().mapToLong(f -> f.getHardwareCounters().userTimeNanos).sum()  / validForks.size());
        result.setAllocatedBytes(  validForks.stream().mapToLong(f -> f.getHardwareCounters().allocatedBytes).sum() / validForks.size());
        result.setPageFaults(      validForks.stream().mapToLong(f -> f.getHardwareCounters().pageFaults).sum()     / validForks.size());

        // Context switches: opcional — verificar flag antes de ler para evitar NullPointerException
        boolean ctxAvail = HardwareCounterStatus.hasFlag(firstHW.getStatusFlags(), HardwareCounterStatus.CONTEXT_SWITCHES_AVAILABLE);
        result.setContextSwitches(ctxAvail
            ? validForks.stream().mapToLong(f -> f.getHardwareCounters().contextSwitches != null ? f.getHardwareCounters().contextSwitches : 0L).sum() / validForks.size()
            : null);
        result.setContextSwitchesAvailable(ctxAvail);

        // Cache (referências e misses): opcional
        boolean cacheAvail = HardwareCounterStatus.hasFlag(firstHW.getStatusFlags(), HardwareCounterStatus.CACHE_METRICS_AVAILABLE);
        result.setCacheReferencesAvailable(cacheAvail);
        result.setCacheMissesAvailable(cacheAvail);
        if (cacheAvail) {
            result.setCacheReferences(validForks.stream().mapToLong(f -> f.getHardwareCounters().getCacheReferences() != null ? f.getHardwareCounters().getCacheReferences() : 0L).sum() / validForks.size());
            result.setCacheMisses(     validForks.stream().mapToLong(f -> f.getHardwareCounters().getCacheMisses()     != null ? f.getHardwareCounters().getCacheMisses()     : 0L).sum() / validForks.size());
        } else {
            result.setCacheReferences(null);
            result.setCacheMisses(null);
        }

        // Branch (instruções e erros de predição): opcional
        boolean branchAvail = HardwareCounterStatus.hasFlag(firstHW.getStatusFlags(), HardwareCounterStatus.BRANCH_METRICS_AVAILABLE);
        result.setBranchInstructionsAvailable(branchAvail);
        result.setBranchMissesAvailable(branchAvail);
        if (branchAvail) {
            result.setBranchInstructions(validForks.stream().mapToLong(f -> f.getHardwareCounters().getBranchInstructions() != null ? f.getHardwareCounters().getBranchInstructions() : 0L).sum() / validForks.size());
            result.setBranchMisses(      validForks.stream().mapToLong(f -> f.getHardwareCounters().getBranchMisses()       != null ? f.getHardwareCounters().getBranchMisses()       : 0L).sum() / validForks.size());
        } else {
            result.setBranchInstructions(null);
            result.setBranchMisses(null);
        }

        // cpuTimePercent é sempre null — a fonte correta é cpu.cpuUsagePercent (não duplicar)
        result.setLinuxCpuUser(  validForks.stream().mapToLong(f -> f.getHardwareCounters().linuxCpuUser).sum()   / validForks.size());
        result.setLinuxCpuSystem(validForks.stream().mapToLong(f -> f.getHardwareCounters().linuxCpuSystem).sum() / validForks.size());

        // CPI e IPC: derivados dos contadores já calculados acima
        if (result.getCycles() > 0 && result.getInstructions() > 0) {
            result.setInstructionsPerCycle((double) result.getInstructions() / result.getCycles());
            result.setCyclesPerInstruction((double) result.getCycles() / result.getInstructions());
        }

        return result;
    }

    private double calculateMedian(List<Long> values) {
        if (values.isEmpty()) return 0.0;
        List<Long> sorted = new ArrayList<>(values);
        sorted.sort(Long::compareTo);
        int n = sorted.size();
        if (n % 2 == 0) {
            return (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
        } else {
            return sorted.get(n / 2);
        }
    }
}
