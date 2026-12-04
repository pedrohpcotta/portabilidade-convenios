package br.com.portabilidade.application.port.out;

import java.util.Objects;
import java.util.UUID;

/** Evento de aplicação publicado pelo adapter de notificação (Java puro, 02 §Regras de dependência). */
public record OperacaoSolicitada(UUID operacaoId) {

    public OperacaoSolicitada {
        Objects.requireNonNull(operacaoId, "operacaoId");
    }
}
