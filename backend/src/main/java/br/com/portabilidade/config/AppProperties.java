package br.com.portabilidade.config;

import jakarta.validation.Valid;
import org.springframework.boot.context.properties.bind.DefaultValue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Chaves {@code app.*} (02 §Configuração), validadas na subida. Segredos vêm de variáveis de ambiente; defaults só no
 * perfil {@code local} (CLAUDE.md §6).
 */
@Validated
@ConfigurationProperties("app")
public record AppProperties(@NotNull ZoneId zone,
                            @NotBlank String credorCessionario,
                            @NotBlank String termoVersao,
                            @NotNull @Valid Central central,
                            @NotNull @Valid Envio envio,
                            @NotNull @Valid Consulta consulta,
                            @NotNull @Valid Workers workers,
                            @NotNull @Valid @DefaultValue Cors cors) {

    public record Central(@NotNull URI baseUrl,
                          @NotBlank String keyId,
                          @NotBlank String hmacSecret,
                          @NotNull @DurationMin(millis = 1) Duration connectTimeout,
                          @NotNull @DurationMin(millis = 1) Duration readTimeout,
                          @NotNull @DurationMin(seconds = 1) Duration clockSkewTolerance) {
    }

    public record Envio(@NotNull @DurationMin(millis = 1) Duration baseDelay,
                        @NotNull @DurationMin(millis = 1) Duration maxDelay,
                        @Positive int maxTentativas) {
    }

    public record Consulta(@NotNull @DurationMin(millis = 1) Duration baseDelay,
                           @NotNull @DurationMin(millis = 1) Duration maxDelay,
                           @Positive int maxTentativas,
                           @NotNull @DurationMin(millis = 1) Duration prazoMaximo) {
    }

    /** Origens do frontend liberadas no CORS (D41). */
    public record Cors(@NotEmpty List<@NotBlank String> allowedOrigins) {
    }

    public record Workers(boolean enabled,
                          @NotNull @DurationMin(millis = 1) Duration pollInterval,
                          @Positive int batchSize) {
    }
}
