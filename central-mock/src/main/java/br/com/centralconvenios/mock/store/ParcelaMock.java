package br.com.centralconvenios.mock.store;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Parcela da agenda na Central. Imutável: mudanças de status geram uma nova instância no {@link AgendaStore}. */
public record ParcelaMock(
        String parcelaId,
        String beneficiarioId,
        String convenioId,
        BigDecimal valor,
        LocalDate dataDesconto,
        StatusParcela status,
        String credorAtual) {

    public ParcelaMock comStatus(StatusParcela novoStatus, String novoCredor) {
        return new ParcelaMock(parcelaId, beneficiarioId, convenioId, valor, dataDesconto, novoStatus, novoCredor);
    }
}
