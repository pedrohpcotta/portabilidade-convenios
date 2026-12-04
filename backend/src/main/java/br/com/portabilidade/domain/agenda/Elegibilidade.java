package br.com.portabilidade.domain.agenda;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Regra de elegibilidade (CA-02.3, U-08): elegível ⇔ ABERTA, dataDesconto > hoje e não reservada localmente.
 * Com mais de um motivo, vale a prioridade EM_OPERACAO_LOCAL > STATUS_NAO_ABERTA > DATA_PASSADA.
 */
public final class Elegibilidade {

    private Elegibilidade() {
    }

    /** Vazio = elegível. {@code hoje} é a data de negócio em {@code app.zone}. */
    public static Optional<MotivoInelegibilidade> avaliar(Parcela parcela, LocalDate hoje, boolean emOperacaoLocal) {
        if (emOperacaoLocal) {
            return Optional.of(MotivoInelegibilidade.EM_OPERACAO_LOCAL);
        }
        if (parcela.status() != StatusParcela.ABERTA) {
            return Optional.of(MotivoInelegibilidade.STATUS_NAO_ABERTA);
        }
        if (!parcela.dataDesconto().isAfter(hoje)) {
            return Optional.of(MotivoInelegibilidade.DATA_PASSADA);
        }
        return Optional.empty();
    }

    /** Data de negócio ("hoje") de um instante na zona configurada. */
    public static LocalDate hoje(Instant agora, ZoneId zona) {
        return LocalDate.ofInstant(agora, zona);
    }
}
