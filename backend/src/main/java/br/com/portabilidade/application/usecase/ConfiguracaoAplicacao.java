package br.com.portabilidade.application.usecase;

import java.time.ZoneId;
import java.util.Objects;

/**
 * Valores de configuração que os casos de uso usam, montados a partir de {@code app.*} pelo pacote {@code config}
 * (a aplicação não depende de {@code AppProperties}).
 */
public record ConfiguracaoAplicacao(ZoneId zona, String credorCessionario, String termoVersao) {

    public ConfiguracaoAplicacao {
        Objects.requireNonNull(zona, "zona");
        Objects.requireNonNull(credorCessionario, "credorCessionario");
        Objects.requireNonNull(termoVersao, "termoVersao");
    }
}
