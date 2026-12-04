package br.com.portabilidade.adapter.in.web;

import br.com.portabilidade.application.port.in.ConsultarAgenda;
import br.com.portabilidade.application.port.in.ConsultarAgenda.AgendaConsultada;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** RF-02 (05 §Agenda). O record da aplicação já é o formato da resposta. */
@RestController
@Tag(name = "Agenda")
class AgendaController {

    private final ConsultarAgenda consultarAgenda;

    AgendaController(ConsultarAgenda consultarAgenda) {
        this.consultarAgenda = consultarAgenda;
    }

    @GetMapping("/api/v1/beneficiarios/{beneficiarioId}/agenda")
    @Operation(summary = "Agenda de descontos com elegibilidade (agenda da Central + reservas locais)")
    AgendaConsultada consultar(@PathVariable String beneficiarioId) {
        return consultarAgenda.consultar(beneficiarioId);
    }
}
