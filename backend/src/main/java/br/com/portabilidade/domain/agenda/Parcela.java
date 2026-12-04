package br.com.portabilidade.domain.agenda;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/** Parcela da agenda, consultada ao vivo na Central (não persistida). */
public record Parcela(String parcelaId, String convenioId, String convenioNome, BigDecimal valor,
                      LocalDate dataDesconto, StatusParcela status, String credorAtual) {

    public Parcela {
        Objects.requireNonNull(parcelaId, "parcelaId");
        Objects.requireNonNull(valor, "valor");
        Objects.requireNonNull(dataDesconto, "dataDesconto");
        Objects.requireNonNull(status, "status");
    }
}
