package br.com.portabilidade.application.port.in;

import br.com.portabilidade.domain.operacao.StatusOperacao;
import java.util.Set;

/** Filtro do painel (RF-08): {@code beneficiarioId} nulo = todos; {@code status} vazio = todos. */
public record FiltroOperacoes(String beneficiarioId, Set<StatusOperacao> status) {

    public FiltroOperacoes {
        status = status == null ? Set.of() : Set.copyOf(status);
    }
}
