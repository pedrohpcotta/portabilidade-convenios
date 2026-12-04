package br.com.portabilidade.adapter.in.web;

import br.com.portabilidade.adapter.in.web.OperacaoResponse.ContaRecebimentoResponse;
import br.com.portabilidade.application.port.in.ConsultarOperacoes;
import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** RF-07 / CA-07.3 (05 §Carteira). */
@RestController
@Tag(name = "Carteira")
class CarteiraController {

    private final ConsultarOperacoes consultarOperacoes;

    CarteiraController(ConsultarOperacoes consultarOperacoes) {
        this.consultarOperacoes = consultarOperacoes;
    }

    record CarteiraItemResponse(String parcelaId, UUID operacaoId, String convenioId, BigDecimal valor,
                                LocalDate dataDesconto, ContaRecebimentoResponse contaRecebimento,
                                Instant incluidaEm) {

        static CarteiraItemResponse de(CarteiraRecebivel c) {
            return new CarteiraItemResponse(c.parcelaId(), c.operacaoId(), c.convenioId(), c.valor(),
                    c.dataDesconto(), ContaRecebimentoResponse.de(c.conta()), c.incluidaEm());
        }
    }

    @GetMapping("/api/v1/carteira")
    @Operation(summary = "Parcelas portadas do beneficiário, com a conta de recebimento mascarada")
    List<CarteiraItemResponse> listar(@RequestParam String beneficiarioId) {
        return consultarOperacoes.carteira(beneficiarioId).stream().map(CarteiraItemResponse::de).toList();
    }
}
