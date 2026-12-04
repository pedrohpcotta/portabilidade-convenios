package br.com.portabilidade.domain.operacao;

import java.time.Duration;
import java.util.Objects;

/** Limites da consulta de status (app.consulta.*), passados pela application ao agregado. */
public record LimitesConsulta(int maxTentativas, Duration prazoMaximo) {

    public LimitesConsulta {
        Objects.requireNonNull(prazoMaximo, "prazoMaximo");
        if (maxTentativas <= 0) {
            throw new IllegalArgumentException("maxTentativas deve ser > 0");
        }
        if (prazoMaximo.isZero() || prazoMaximo.isNegative()) {
            throw new IllegalArgumentException("prazoMaximo deve ser > 0");
        }
    }
}
