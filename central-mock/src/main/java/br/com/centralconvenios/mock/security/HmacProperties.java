package br.com.centralconvenios.mock.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Chave HMAC aceita pela Central (04 §Configuração do mock, D14). */
@Validated
@ConfigurationProperties("central.hmac")
public record HmacProperties(
        @NotBlank String keyId,
        @NotBlank String secret,
        @NotNull Duration clockSkewTolerance) {
}
