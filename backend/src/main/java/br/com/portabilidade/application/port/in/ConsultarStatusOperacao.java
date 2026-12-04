package br.com.portabilidade.application.port.in;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Consulta de status na Central para operações {@code PENDENTE} (06 §2, RNF-03, RF-04, RF-07). */
public interface ConsultarStatusOperacao {

    /**
     * Mesmo contrato de {@link EnviarOperacao#processarProxima}: reivindica com SKIP LOCKED a próxima {@code PENDENTE}
     * vencida, consulta a Central e grava estado + eventos (e a carteira, na confirmação) numa transação própria.
     */
    Optional<UUID> processarProxima(Optional<UUID> somenteId, Set<UUID> ignorar, Consumer<UUID> aoReivindicar);

    default Optional<UUID> processarProxima(Optional<UUID> somenteId, Set<UUID> ignorar) {
        return processarProxima(somenteId, ignorar, id -> { });
    }
}
