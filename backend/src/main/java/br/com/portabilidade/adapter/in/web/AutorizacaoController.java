package br.com.portabilidade.adapter.in.web;

import br.com.portabilidade.application.port.in.RegistrarAutorizacao;
import br.com.portabilidade.application.port.in.RegistrarAutorizacao.ResultadoAutorizacao;
import br.com.portabilidade.domain.autorizacao.Autorizacao;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** RF-01 (05 §Autorizações). */
@RestController
@RequestMapping("/api/v1/autorizacoes")
@Tag(name = "Autorizações")
class AutorizacaoController {

    private final RegistrarAutorizacao registrarAutorizacao;

    AutorizacaoController(RegistrarAutorizacao registrarAutorizacao) {
        this.registrarAutorizacao = registrarAutorizacao;
    }

    record AutorizacaoRequest(@NotBlank @Size(max = 64) String beneficiarioId,
                              @NotBlank @Size(max = 64) String convenioId,
                              Boolean aceiteTermo) {
    }

    record AutorizacaoResponse(UUID id, String autorizacaoCentralId, String beneficiarioId, String convenioId,
                               String termoVersao, Instant aceitoEm, String canal) {

        static AutorizacaoResponse de(Autorizacao a) {
            return new AutorizacaoResponse(a.id(), a.autorizacaoCentralId(), a.beneficiarioId(), a.convenioId(),
                    a.termoVersao(), a.aceitoEm(), a.canal());
        }
    }

    @PostMapping
    @Operation(summary = "Registra o opt-in na Central (201) ou devolve o existente (200)")
    ResponseEntity<AutorizacaoResponse> registrar(@Valid @RequestBody AutorizacaoRequest corpo) {
        ResultadoAutorizacao r = registrarAutorizacao.registrar(corpo.beneficiarioId(), corpo.convenioId(),
                corpo.aceiteTermo());
        return ResponseEntity.status(r.criada() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(AutorizacaoResponse.de(r.autorizacao()));
    }

    @GetMapping
    @Operation(summary = "Autorizações do beneficiário")
    List<AutorizacaoResponse> listar(@RequestParam String beneficiarioId) {
        return registrarAutorizacao.listar(beneficiarioId).stream().map(AutorizacaoResponse::de).toList();
    }
}
