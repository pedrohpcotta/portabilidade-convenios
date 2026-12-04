package br.com.centralconvenios.mock.api;

import br.com.centralconvenios.mock.store.AgendaStore;
import br.com.centralconvenios.mock.store.AutorizacaoStore;
import br.com.centralconvenios.mock.store.ParcelaMock;
import br.com.centralconvenios.mock.store.StatusParcela;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /beneficiarios/{id}/agenda} (04 §2): só parcelas dos convênios autorizados. */
@RestController
public class AgendaController {

    public record ParcelaResponse(String parcelaId, String convenioId, BigDecimal valor, LocalDate dataDesconto,
                                  StatusParcela status, String credorAtual) {

        static ParcelaResponse de(ParcelaMock p) {
            return new ParcelaResponse(p.parcelaId(), p.convenioId(), p.valor(), p.dataDesconto(), p.status(),
                    p.credorAtual());
        }
    }

    private final AutorizacaoStore autorizacoes;
    private final AgendaStore agendas;

    public AgendaController(AutorizacaoStore autorizacoes, AgendaStore agendas) {
        this.autorizacoes = autorizacoes;
        this.agendas = agendas;
    }

    @GetMapping("/beneficiarios/{beneficiarioId}/agenda")
    public List<ParcelaResponse> agenda(@PathVariable String beneficiarioId) {
        List<String> convenios = autorizacoes.convenioIdsAutorizados(beneficiarioId);
        if (convenios.isEmpty()) {
            throw new CentralException(HttpStatus.FORBIDDEN, "AUTORIZACAO_NAO_ENCONTRADA",
                    "Beneficiário sem autorização registrada na Central.");
        }
        return agendas.agenda(beneficiarioId, convenios).stream().map(ParcelaResponse::de).toList();
    }
}
