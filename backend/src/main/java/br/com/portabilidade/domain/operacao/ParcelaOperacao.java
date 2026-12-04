package br.com.portabilidade.domain.operacao;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;

/** Snapshot da parcela da agenda no momento da solicitação. Valor com escala 2. */
public record ParcelaOperacao(String parcelaId, String convenioId, BigDecimal valor, LocalDate dataDesconto) {

    public ParcelaOperacao {
        Objects.requireNonNull(parcelaId, "parcelaId");
        Objects.requireNonNull(convenioId, "convenioId");
        Objects.requireNonNull(valor, "valor");
        Objects.requireNonNull(dataDesconto, "dataDesconto");
        if (valor.signum() <= 0) {
            throw new IllegalArgumentException("valor deve ser positivo");
        }
        valor = valor.setScale(2, RoundingMode.UNNECESSARY);
    }
}
