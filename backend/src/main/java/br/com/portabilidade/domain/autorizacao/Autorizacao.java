package br.com.portabilidade.domain.autorizacao;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Opt-in do beneficiário para um convênio (03 §Outras entidades). Único por (beneficiarioId, convenioId). */
public record Autorizacao(UUID id, String beneficiarioId, String convenioId, String autorizacaoCentralId,
                          String termoVersao, Instant aceitoEm, String canal, StatusAutorizacao status) {

    public Autorizacao {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(beneficiarioId, "beneficiarioId");
        Objects.requireNonNull(convenioId, "convenioId");
        Objects.requireNonNull(autorizacaoCentralId, "autorizacaoCentralId");
        Objects.requireNonNull(termoVersao, "termoVersao");
        Objects.requireNonNull(aceitoEm, "aceitoEm");
        Objects.requireNonNull(canal, "canal");
        Objects.requireNonNull(status, "status");
    }
}
