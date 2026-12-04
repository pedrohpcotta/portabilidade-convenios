package br.com.portabilidade.adapter.in.web;

import br.com.portabilidade.application.port.in.ConfiguracaoPublica;
import br.com.portabilidade.application.port.in.ConsultarConfiguracao;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** D68 — o frontend lê daqui o credor cessionário (tela 3) e a versão do termo (opt-in). */
@RestController
@Tag(name = "Configuração")
class ConfiguracaoController {

    private final ConsultarConfiguracao consultarConfiguracao;

    ConfiguracaoController(ConsultarConfiguracao consultarConfiguracao) {
        this.consultarConfiguracao = consultarConfiguracao;
    }

    record ConfiguracaoResponse(String credorCessionario, String termoVersao) {
    }

    @GetMapping("/api/v1/configuracao")
    @Operation(summary = "Credor cessionário e versão do termo de consentimento em uso")
    ConfiguracaoResponse consultar() {
        ConfiguracaoPublica c = consultarConfiguracao.consultar();
        return new ConfiguracaoResponse(c.credorCessionario(), c.termoVersao());
    }
}
