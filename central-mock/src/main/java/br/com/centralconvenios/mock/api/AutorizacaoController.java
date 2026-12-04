package br.com.centralconvenios.mock.api;

import br.com.centralconvenios.mock.store.Autorizacao;
import br.com.centralconvenios.mock.store.AutorizacaoStore;
import br.com.centralconvenios.mock.store.ConvenioCatalogo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** {@code POST /autorizacoes} (04 §1): idempotente por (beneficiário, convênio). Sem falhas aleatórias. */
@RestController
public class AutorizacaoController {

    public record AutorizacaoRequest(
            @NotBlank @Size(max = 64) String beneficiarioId,
            @NotBlank @Size(max = 64) String convenioId) {
    }

    public record AutorizacaoResponse(String autorizacaoId, String beneficiarioId, String convenioId,
                                      Instant criadaEm) {

        static AutorizacaoResponse de(Autorizacao a) {
            return new AutorizacaoResponse(a.autorizacaoId(), a.beneficiarioId(), a.convenioId(), a.criadaEm());
        }
    }

    private final AutorizacaoStore autorizacoes;
    private final ConvenioCatalogo catalogo;

    public AutorizacaoController(AutorizacaoStore autorizacoes, ConvenioCatalogo catalogo) {
        this.autorizacoes = autorizacoes;
        this.catalogo = catalogo;
    }

    @PostMapping("/autorizacoes")
    @ResponseStatus(HttpStatus.CREATED)
    public AutorizacaoResponse registrar(@Valid @RequestBody AutorizacaoRequest req) {
        if (catalogo.buscar(req.convenioId()).isEmpty()) {
            throw new CentralException(HttpStatus.NOT_FOUND, "CONVENIO_NAO_ENCONTRADO",
                    "Convênio não encontrado: " + req.convenioId());
        }
        return AutorizacaoResponse.de(autorizacoes.registrar(req.beneficiarioId(), req.convenioId()));
    }
}
