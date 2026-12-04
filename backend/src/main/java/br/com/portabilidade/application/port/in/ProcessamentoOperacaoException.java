package br.com.portabilidade.application.port.in;

import java.util.Objects;
import java.util.UUID;

/**
 * Falha inesperada no processamento assíncrono de UMA operação (D44). A transação dela já fez rollback; o worker
 * registra, pula a operação neste lote e segue com as outras.
 */
public class ProcessamentoOperacaoException extends RuntimeException {

    private final UUID operacaoId;

    public ProcessamentoOperacaoException(UUID operacaoId, Throwable causa) {
        super("Falha inesperada ao processar a operação " + operacaoId, causa);
        this.operacaoId = Objects.requireNonNull(operacaoId, "operacaoId");
    }

    public UUID operacaoId() {
        return operacaoId;
    }
}
