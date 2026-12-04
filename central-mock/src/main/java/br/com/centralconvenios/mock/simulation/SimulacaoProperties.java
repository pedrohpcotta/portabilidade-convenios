package br.com.centralconvenios.mock.simulation;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuração da simulação (04 §Falhas aleatórias). {@code habilitada=false} desliga as quatro falhas aleatórias;
 * {@code taxaRejeicao} é a decisão de negócio da Central e vale sempre.
 */
@Validated
@ConfigurationProperties("simulacao")
public record SimulacaoProperties(
        boolean habilitada,
        @DecimalMin("0.0") @DecimalMax("1.0") double taxaIndisponibilidade,
        @DecimalMin("0.0") @DecimalMax("1.0") double taxaTimeout,
        @DecimalMin("0.0") @DecimalMax("1.0") double taxaTimeoutAposProcessar,
        @DecimalMin("0.0") @DecimalMax("1.0") double taxaRespostaInvalida,
        @DecimalMin("0.0") @DecimalMax("1.0") double taxaRejeicao,
        @PositiveOrZero long latenciaMinMs,
        @PositiveOrZero long latenciaMaxMs,
        @NotNull Duration duracaoTimeout) {

    @JsonIgnore
    @AssertTrue(message = "latenciaMinMs deve ser menor ou igual a latenciaMaxMs")
    public boolean isLatenciaCoerente() {
        return latenciaMinMs <= latenciaMaxMs;
    }

    @JsonIgnore
    @AssertTrue(message = "a soma das taxas de falha não pode passar de 1.0")
    public boolean isSomaDasFalhasValida() {
        BigDecimal soma = BigDecimal.valueOf(taxaIndisponibilidade)
                .add(BigDecimal.valueOf(taxaTimeout))
                .add(BigDecimal.valueOf(taxaTimeoutAposProcessar))
                .add(BigDecimal.valueOf(taxaRespostaInvalida));
        return soma.compareTo(BigDecimal.ONE) <= 0;
    }
}
