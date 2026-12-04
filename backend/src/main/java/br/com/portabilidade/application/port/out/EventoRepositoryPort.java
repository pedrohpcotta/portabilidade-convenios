package br.com.portabilidade.application.port.out;

import br.com.portabilidade.domain.operacao.EventoOperacao;
import java.util.List;
import java.util.UUID;

/** Trilha de auditoria append-only (RNF-05): só anexa e lista, nunca altera nem remove. */
public interface EventoRepositoryPort {

    void anexar(UUID operacaoId, List<EventoOperacao> eventos);

    /** Em ordem de gravação. O {@code detalhe} volta em tipos JSON (Instant como texto ISO-8601, decimais BigDecimal). */
    List<EventoOperacao> listarPorOperacao(UUID operacaoId);
}
