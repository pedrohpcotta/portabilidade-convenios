package br.com.portabilidade.application.port.out.central;

import br.com.portabilidade.domain.agenda.StatusParcela;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Parcela da agenda da Central; {@code credorAtual} é [ext] e pode faltar. */
public record ParcelaCentral(String parcelaId, String convenioId, BigDecimal valor, LocalDate dataDesconto,
                             StatusParcela status, String credorAtual) {
}
