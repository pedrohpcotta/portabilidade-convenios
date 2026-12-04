package br.com.portabilidade.adapter.in.web;

import br.com.portabilidade.application.port.in.Convenio;
import br.com.portabilidade.application.port.in.ListarConvenios;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/convenios")
@Tag(name = "Convênios")
class ConvenioController {

    private final ListarConvenios listarConvenios;

    ConvenioController(ListarConvenios listarConvenios) {
        this.listarConvenios = listarConvenios;
    }

    @GetMapping
    @Operation(summary = "Convênios da Central (cache de 10 min)")
    List<Convenio> listar() {
        return listarConvenios.listar();
    }
}
