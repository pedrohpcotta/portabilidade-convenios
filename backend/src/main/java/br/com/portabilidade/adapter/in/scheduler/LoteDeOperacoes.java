package br.com.portabilidade.adapter.in.scheduler;

import br.com.portabilidade.application.port.in.ProcessamentoOperacaoException;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * Laço comum dos workers (D43/D44): reivindica e processa uma operação por vez, cada uma na sua transação, até o
 * {@code batch-size}. Cada operação é processada no máximo uma vez por lote ({@code ignorar}). A falha inesperada de
 * uma operação é registrada e não derruba o lote; uma falha fora do processamento (ex.: banco fora) encerra o lote
 * sem lançar, e o próximo ciclo tenta de novo.
 */
final class LoteDeOperacoes {

    /** O mesmo método para o lote e para o disparo por id (use case de envio ou de consulta). */
    @FunctionalInterface
    interface Processador {
        Optional<UUID> processarProxima(Optional<UUID> somenteId, Set<UUID> ignorar, Consumer<UUID> aoReivindicar);
    }

    private static final Logger log = LoggerFactory.getLogger(LoteDeOperacoes.class);
    /** Chave do MDC com o id da operação em processamento (aparece no padrão de log, ao lado do correlationId). */
    static final String MDC_OPERACAO = "operacaoId";

    private final String nome;
    private final int tamanho;
    private final Processador processador;

    LoteDeOperacoes(String nome, int tamanho, Processador processador) {
        this.nome = nome;
        this.tamanho = tamanho;
        this.processador = processador;
    }

    int processar() {
        Set<UUID> ignorar = new HashSet<>();
        int processadas = 0;
        while (ignorar.size() < tamanho) {
            try {
                Optional<UUID> id = processador.processarProxima(Optional.empty(), Set.copyOf(ignorar),
                        LoteDeOperacoes::marcar);
                if (id.isEmpty()) {
                    break;
                }
                ignorar.add(id.get());
                processadas++;
            } catch (ProcessamentoOperacaoException e) {
                log.error("Worker de {}: falha inesperada na operação {}; segue o lote", nome, e.operacaoId(),
                        e.getCause());
                ignorar.add(e.operacaoId());
            } catch (RuntimeException e) {
                log.error("Worker de {}: lote interrompido; o próximo ciclo tenta de novo", nome, e);
                break;
            } finally {
                MDC.remove(MDC_OPERACAO);
            }
        }
        if (processadas > 0) {
            log.debug("Worker de {}: {} operação(ões) processada(s)", nome, processadas);
        }
        return processadas;
    }

    boolean processarUma(UUID id) {
        marcar(id);
        try {
            return processador.processarProxima(Optional.of(id), Set.of(), LoteDeOperacoes::marcar).isPresent();
        } catch (ProcessamentoOperacaoException e) {
            log.error("Worker de {}: falha inesperada na operação {}; o scheduler tenta de novo", nome, id,
                    e.getCause());
            return false;
        } catch (RuntimeException e) {
            log.error("Worker de {}: falha ao processar a operação {}; o scheduler tenta de novo", nome, id, e);
            return false;
        } finally {
            MDC.remove(MDC_OPERACAO);
        }
    }

    private static void marcar(UUID operacaoId) {
        MDC.put(MDC_OPERACAO, operacaoId.toString());
    }
}
