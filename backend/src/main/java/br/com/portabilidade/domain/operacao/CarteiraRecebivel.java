package br.com.portabilidade.domain.operacao;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Parcela portada incluída na carteira de recebíveis do cessionário (03 §Outras entidades, RF-07). */
public record CarteiraRecebivel(UUID id, String parcelaId, UUID operacaoId, String beneficiarioId, String convenioId,
                                BigDecimal valor, LocalDate dataDesconto, ContaRecebimento conta,
                                Instant incluidaEm) {

    public CarteiraRecebivel {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(parcelaId, "parcelaId");
        Objects.requireNonNull(operacaoId, "operacaoId");
        Objects.requireNonNull(beneficiarioId, "beneficiarioId");
        Objects.requireNonNull(convenioId, "convenioId");
        Objects.requireNonNull(valor, "valor");
        Objects.requireNonNull(dataDesconto, "dataDesconto");
        Objects.requireNonNull(conta, "conta");
        Objects.requireNonNull(incluidaEm, "incluidaEm");
    }
}
