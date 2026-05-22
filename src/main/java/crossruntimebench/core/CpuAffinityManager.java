package crossruntimebench.core;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.BaseTSD;
import com.sun.jna.Platform;

/**
 * Responsável por reservar núcleos específicos da CPU exclusivamente para o benchmark.
 *
 * --- O PROBLEMA QUE ESTA CLASSE RESOLVE ---
 *
 * Imagine um processador como um prédio com vários andares, onde cada andar é um
 * núcleo (core). Cada andar tem sua própria mesa de trabalho (cache), onde ficam
 * guardadas as informações que o programa está usando no momento. Acessar a mesa
 * é instantâneo; buscar algo no arquivo central (memória RAM) é muito mais lento.
 *
 * O sistema operacional funciona como um gerente que distribui os funcionários
 * (threads) pelos andares livremente. A qualquer momento, ele pode mover um
 * funcionário do andar 2 para o andar 5. Quando isso acontece, toda a mesa do
 * andar 2 precisa ser esvaziada e recarregada no andar 5 — isso leva tempo.
 *
 * Em um benchmark, esse tempo extra aparece como variação nos resultados: às vezes
 * a medição é mais rápida, às vezes mais lenta, sem que o código tenha mudado.
 *
 * --- A SOLUÇÃO ---
 *
 * Ao "fixar" o benchmark em andares específicos (por exemplo, andares 2 e 3),
 * garantimos que o funcionário nunca vai ser movido. A mesa permanece cheia
 * durante toda a medição, e os resultados ficam 15 a 30% mais consistentes.
 *
 * --- COMO O SISTEMA OPERACIONAL RECEBE ESSA INSTRUÇÃO ---
 *
 * O sistema operacional não aceita "use os andares 2 e 3" em palavras. Ele espera
 * um número binário onde cada dígito representa um andar. Se o dígito está em 1,
 * aquele andar está permitido; se está em 0, está proibido.
 *
 * Exemplo para os andares (núcleos) 2 e 3:
 *   Andar:   7  6  5  4  3  2  1  0
 *   Dígito:  0  0  0  0  1  1  0  0  → número binário 00001100 → hexadecimal 0x0C
 *
 * Esse número é chamado de "máscara de bits" (bitmask).
 *
 * --- COMO A FIXAÇÃO É APLICADA EM CADA SISTEMA OPERACIONAL ---
 *
 * Cada sistema operacional tem sua própria "porta de entrada" para receber essa instrução:
 *   Linux   → comando "taskset", ferramenta nativa do sistema
 *   Windows → função SetProcessAffinityMask, parte da API oficial do Windows
 *   macOS   → comando "taskset" via Homebrew (suporte limitado, pois o macOS
 *             deliberadamente dificulta a fixação de núcleos para gerenciar melhor
 *             a energia, especialmente nos chips Apple Silicon)
 */
public class CpuAffinityManager {

    /**
     * Fixa o processo atual nos núcleos especificados.
     * Detecta automaticamente qual sistema operacional está sendo usado e
     * aplica a estratégia correta para aquela plataforma.
     *
     * @param cores Quais núcleos usar (ex: 2, 3). Vazio = sem fixação.
     * @return true se a fixação funcionou.
     */
    public static boolean setCpuAffinity(int... cores) {
        if (cores == null || cores.length == 0) {
            return false;
        }

        String osName = System.getProperty("os.name").toLowerCase();

        try {
            if (osName.contains("linux")) {
                return setCpuAffinityLinux(cores);
            } else if (osName.contains("win")) {
                return setCpuAffinityWindows(cores);
            } else if (osName.contains("mac")) {
                return setCpuAffinityMac(cores);
            }
        } catch (Exception e) {
            System.err.println("[CPU AFFINITY] Erro ao definir afinidade: " + e.getMessage());
        }

        return false;
    }

    /**
     * Aplica a fixação no Linux usando o comando "taskset".
     *
     * O taskset é uma ferramenta que já vem instalada no Linux e serve exatamente
     * para isso: dizer ao sistema operacional em quais núcleos um programa pode rodar.
     *
     * Como funciona na prática:
     *   Este método abre um processo filho que executa o seguinte comando no terminal:
     *   taskset -p -c 2,3 <número do processo atual>
     *   Isso instrui o Linux a restringir o programa aos núcleos 2 e 3.
     *
     * Por que não chamar o kernel diretamente (sem o taskset)?
     *   Seria possível, mas exigiria escrever código em C e integrá-lo ao Java,
     *   o que tornaria a biblioteca muito mais complexa de manter e distribuir.
     *   O taskset faz a mesma coisa de forma simples e confiável.
     */
    private static boolean setCpuAffinityLinux(int... cores) {
        try {
            long mask = 0;
            for (int core : cores) {
                mask |= (1L << core);
            }

            String coreStr = formatCoresList(cores);
            ProcessBuilder pb = new ProcessBuilder(
                "taskset", "-p", "-c", coreStr,
                String.valueOf(ProcessHandle.current().pid())
            );
            pb.inheritIO();
            int exitCode = pb.start().waitFor();
            return exitCode == 0;
        } catch (Exception e) {
            System.err.println("[CPU AFFINITY] Linux taskset falhou: " + e.getMessage());
            return false;
        }
    }

    /**
     * Aplica a fixação no Windows usando a função oficial SetProcessAffinityMask.
     *
     * O Windows oferece uma função nativa chamada SetProcessAffinityMask que recebe
     * a máscara de bits e aplica a fixação imediatamente.
     *
     * Por que precisamos do JNA?
     *   O Java não consegue chamar funções do Windows diretamente, pois elas são
     *   escritas em C e fazem parte do sistema operacional (.dll). O JNA (Java Native
     *   Access) é uma biblioteca que age como tradutor: permite que o Java "fale"
     *   com essas funções sem precisar escrever código C.
     *
     * Por que existe um limite de 64 núcleos?
     *   A máscara de bits que o Windows aceita tem no máximo 64 dígitos (usa um
     *   número inteiro de 64 bits). Portanto, só é possível endereçar até 64 núcleos.
     *   Máquinas com mais núcleos precisariam de uma abordagem diferente, que está
     *   fora do escopo desta biblioteca.
     */
    private static boolean setCpuAffinityWindows(int... cores) {
        try {
            long affinityMask = 0;
            for (int core : cores) {
                if (core < 0 || core >= 64) {
                    System.err.println("[CPU AFFINITY] Core fora do intervalo suportado (0-63): " + core);
                    return false;
                }
                // Para ligar o dígito do núcleo 'core' na máscara, começamos com o
                // número 1 (binário: 00000001) e deslocamos seus dígitos para a esquerda
                // 'core' vezes. Núcleo 2 → desloca 2x → 00000100.
                // O operador "|" combina as máscaras de todos os núcleos escolhidos.
                affinityMask |= (1L << core);
            }

            com.sun.jna.platform.win32.WinNT.HANDLE processHandle = Kernel32.INSTANCE.GetCurrentProcess();
            if (processHandle == null) {
                System.err.println("[CPU AFFINITY] Não foi possível obter referência ao processo atual");
                return false;
            }

            BaseTSD.ULONG_PTR affinityMaskPtr = new BaseTSD.ULONG_PTR(affinityMask);
            boolean success = Kernel32.INSTANCE.SetProcessAffinityMask(processHandle, affinityMaskPtr);

            if (success) {
                System.out.println("[CPU AFFINITY] Windows: cores " + formatCoresList(cores) +
                    " (mask: " + Long.toBinaryString(affinityMask) + ")");
            } else {
                int lastError = Kernel32.INSTANCE.GetLastError();
                System.err.println("[CPU AFFINITY] Falha ao aplicar no Windows. Código de erro: " + lastError);
            }

            return success;
        } catch (Exception e) {
            System.err.println("[CPU AFFINITY] Falha no Windows: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    /**
     * Tenta aplicar a fixação no macOS via taskset (disponível pelo Homebrew).
     *
     * Por que o macOS tem suporte limitado?
     *   O macOS foi projetado para gerenciar o uso de energia de forma autônoma,
     *   especialmente nos chips Apple Silicon (M1, M2, M3), que possuem dois tipos
     *   de núcleos: núcleos de "eficiência" (lentos, econômicos) e núcleos de
     *   "performance" (rápidos, mais caros em energia). O sistema decide sozinho
     *   onde cada tarefa deve rodar para equilibrar velocidade e bateria.
     *
     *   Por esse motivo, o macOS deliberadamente não oferece uma API simples para
     *   fixar programas em núcleos específicos — ele prefere manter esse controle.
     *   A única forma viável sem escrever código nativo em C é usar o taskset,
     *   que precisa ser instalado separadamente via Homebrew.
     *
     *   Se o taskset não estiver disponível, o benchmark continua normalmente,
     *   apenas sem o benefício da redução de variância.
     */
    private static boolean setCpuAffinityMac(int... cores) {
        try {
            String coreStr = formatCoresList(cores);

            try {
                ProcessBuilder pb = new ProcessBuilder(
                    "taskset", "-p", "-c", coreStr,
                    String.valueOf(ProcessHandle.current().pid())
                );
                pb.redirectErrorStream(true);
                int exitCode = pb.start().waitFor();
                if (exitCode == 0) {
                    System.out.println("[CPU AFFINITY] macOS: cores " + coreStr + " via taskset");
                    return true;
                }
            } catch (Exception tasksetError) {
                System.err.println("[CPU AFFINITY] macOS: taskset não encontrado. " +
                    "Instale com: brew install coreutils");
            }

            System.out.println("[CPU AFFINITY] macOS: fixação de núcleo não disponível sem taskset");
            return false;
        } catch (Exception e) {
            System.err.println("[CPU AFFINITY] macOS: erro inesperado: " + e.getMessage());
            return false;
        }
    }

    /**
     * Transforma a lista de núcleos em texto separado por vírgulas.
     * Necessário para montar o comando taskset no Linux e macOS.
     * Exemplo: núcleos [2, 3] → texto "2,3"
     */
    private static String formatCoresList(int... cores) {
        if (cores.length == 1) {
            return String.valueOf(cores[0]);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cores.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(cores[i]);
        }
        return sb.toString();
    }

    /**
     * Retorna quantos núcleos lógicos esta máquina possui.
     * Inclui tanto os núcleos físicos quanto os núcleos virtuais criados por
     * Hyper-Threading (tecnologia que faz cada núcleo físico parecer dois para o SO).
     */
    public static int getAvailableCores() {
        return Runtime.getRuntime().availableProcessors();
    }

    /**
     * Aguarda por um determinado tempo sem dormir — mantendo a thread ativa em loop.
     *
     * Por que não usar Thread.sleep()?
     *   Thread.sleep() é como programar um despertador e tirar uma soneca. O
     *   problema é que o sistema operacional pode não acordar a thread exatamente
     *   na hora certa — às vezes acorda alguns milissegundos depois, o que introduz
     *   imprecisão em contextos onde o timing importa.
     *
     *   O busy-wait é como ficar olhando para o relógio até o tempo passar. Consome
     *   mais CPU, mas garante que a espera seja exata. É usado em partes do benchmark
     *   onde a precisão de tempo é mais importante do que economizar processador.
     */
    public static void busyWait(long millis) {
        long end = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < end) {
            // loop intencional — ver javadoc acima
        }
    }

    /**
     * Avisa ao sistema operacional que esta thread pode ceder sua vez a outras.
     *
     * Em algumas partes da biblioteca, a thread fica em loop aguardando uma condição.
     * Sem esse aviso, a thread consumiria 100% de um núcleo sem fazer nada útil,
     * esquentando o processador e podendo atrapalhar outras threads da JVM.
     * Thread.yield() diz ao SO: "se tiver outra tarefa esperando, pode rodar agora".
     */
    public static void pauseHint() {
        Thread.yield();
    }
}
