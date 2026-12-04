package br.com.portabilidade.application.port.in;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Envio à Central (06 §2, RNF-03). Chamado pelo worker de envio e pelo listener after-commit, pelo mesmo método. */
public interface EnviarOperacao {

    /**
     * Numa transação própria, reivindica com {@code FOR UPDATE SKIP LOCKED} a próxima {@code SOLICITADA} vencida
     * (só {@code somenteId}, se informado; nunca uma de {@code ignorar}), envia e grava estado + eventos (D43).
     *
     * {@code aoReivindicar} recebe o id assim que a linha é travada, antes da chamada à Central: o worker usa para
     * pôr o {@code operacaoId} no MDC.
     *
     * @return o id processado; vazio se não havia operação livre
     * @throws ProcessamentoOperacaoException falha inesperada ao processar a operação reivindicada (já desfeita, D44)
     */
    Optional<UUID> processarProxima(Optional<UUID> somenteId, Set<UUID> ignorar, Consumer<UUID> aoReivindicar);

    /** Sem callback (testes e chamadas que não precisam do id antes do processamento). */
    default Optional<UUID> processarProxima(Optional<UUID> somenteId, Set<UUID> ignorar) {
        return processarProxima(somenteId, ignorar, id -> { });
    }
}
