package br.com.portabilidade.application.usecase;

import br.com.portabilidade.domain.operacao.LimitesConsulta;
import br.com.portabilidade.domain.operacao.LimitesEnvio;
import br.com.portabilidade.domain.shared.BackoffPolicy;
import java.util.Objects;

/** Limites e backoff do envio e da consulta ({@code app.envio.*}, {@code app.consulta.*}), montados em config. */
public record ConfiguracaoWorkers(LimitesEnvio limitesEnvio, BackoffPolicy backoffEnvio,
                                  LimitesConsulta limitesConsulta, BackoffPolicy backoffConsulta) {

    public ConfiguracaoWorkers {
        Objects.requireNonNull(limitesEnvio, "limitesEnvio");
        Objects.requireNonNull(backoffEnvio, "backoffEnvio");
        Objects.requireNonNull(limitesConsulta, "limitesConsulta");
        Objects.requireNonNull(backoffConsulta, "backoffConsulta");
    }
}
