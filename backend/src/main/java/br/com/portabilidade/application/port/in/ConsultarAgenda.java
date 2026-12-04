package br.com.portabilidade.application.port.in;

import br.com.portabilidade.domain.agenda.MotivoInelegibilidade;
import br.com.portabilidade.domain.agenda.StatusParcela;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** RF-02: agenda da Central com a elegibilidade calculada (agenda + reservas locais, CA-02.3). */
public interface ConsultarAgenda {

    AgendaConsultada consultar(String beneficiarioId);

    record AgendaConsultada(String beneficiarioId, Instant consultadaEm, List<ParcelaAgenda> parcelas) {

        public AgendaConsultada {
            parcelas = List.copyOf(parcelas);
        }
    }

    /** {@code motivoInelegibilidade} nulo ⇔ {@code elegivel}. */
    record ParcelaAgenda(String parcelaId, String convenioId, String convenioNome, BigDecimal valor,
                         LocalDate dataDesconto, StatusParcela status, String credorAtual, boolean elegivel,
                         MotivoInelegibilidade motivoInelegibilidade) {
    }
}
