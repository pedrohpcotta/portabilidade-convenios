package br.com.portabilidade.domain.operacao;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Evento da trilha de auditoria (append-only, RNF-05). {@code statusAnterior} só é nulo em OPERACAO_SOLICITADA;
 * eventos sem transição têm {@code statusAnterior == statusNovo} (D6). {@code detalhe} é imutável e ordenado.
 */
public record EventoOperacao(TipoEvento tipo, StatusOperacao statusAnterior, StatusOperacao statusNovo,
                             OrigemEvento origem, Map<String, Object> detalhe, Instant ocorridoEm) {

    public EventoOperacao {
        Objects.requireNonNull(tipo, "tipo");
        Objects.requireNonNull(statusNovo, "statusNovo");
        Objects.requireNonNull(origem, "origem");
        Objects.requireNonNull(ocorridoEm, "ocorridoEm");
        detalhe = detalhe == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(detalhe));
    }

    /** Origem padrão do tipo (03 §Eventos). */
    public static EventoOperacao de(TipoEvento tipo, StatusOperacao anterior, StatusOperacao novo,
                                    Map<String, Object> detalhe, Instant ocorridoEm) {
        return new EventoOperacao(tipo, anterior, novo, tipo.origem(), detalhe, ocorridoEm);
    }
}
