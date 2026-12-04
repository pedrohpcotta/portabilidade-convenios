package br.com.portabilidade.adapter.in.web;

import br.com.portabilidade.application.port.in.IniciarPortabilidade;
import br.com.portabilidade.application.port.in.IniciarPortabilidade.ResultadoSolicitacao;
import br.com.portabilidade.application.port.in.IniciarPortabilidade.SolicitacaoPortabilidade;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** RF-03..RF-05, RF-08 (05 §Operações). */
@RestController
@RequestMapping("/api/v1/operacoes")
@Tag(name = "Operações")
class OperacaoController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final IniciarPortabilidade iniciarPortabilidade;
    private final Validator validator;

    OperacaoController(IniciarPortabilidade iniciarPortabilidade, Validator validator) {
        this.iniciarPortabilidade = iniciarPortabilidade;
        this.validator = validator;
    }

    /** Conta recebida do cliente. O {@code toString} nunca mostra a conta completa (RNF-08). */
    record ContaRecebimentoRequest(
            @NotNull(message = "obrigatório") @Pattern(regexp = "\\d{3}", message = "deve ter 3 dígitos") String banco,
            @NotNull(message = "obrigatório") @Pattern(regexp = "\\d{4}", message = "deve ter 4 dígitos") String agencia,
            @NotNull(message = "obrigatório") @Pattern(regexp = "\\d{1,12}-\\d",
                    message = "deve ter de 1 a 12 dígitos, '-' e o dígito verificador") String conta) {

        @Override
        public String toString() {
            String dv = conta == null || conta.isEmpty() ? "?" : conta.substring(conta.length() - 1);
            return "ContaRecebimentoRequest[banco=" + banco + ", agencia=" + agencia + ", conta=*****-" + dv + "]";
        }
    }

    /** {@code parcelas} vazia ou repetida é regra de negócio (422), não validação de formato (D33). */
    record OperacaoRequest(@NotBlank(message = "obrigatório") @Size(max = 64) String beneficiarioId,
                           List<@NotBlank(message = "obrigatório") @Size(max = 64) String> parcelas,
                           @NotNull(message = "obrigatório") @Valid ContaRecebimentoRequest contaRecebimento) {
    }

    @PostMapping
    @Operation(summary = "Cria a operação (202) ou devolve a existente para a mesma Idempotency-Key (200)")
    ResponseEntity<OperacaoResponse> criar(
            @Parameter(description = "UUID gerado pelo cliente uma vez por intenção de envio", required = true)
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestBody OperacaoRequest corpo) {
        // D33: o header é conferido antes do corpo.
        String chave = IniciarPortabilidade.normalizarChave(idempotencyKey);
        var violacoes = validator.validate(corpo);
        if (!violacoes.isEmpty()) {
            throw new ConstraintViolationException(violacoes);
        }
        ContaRecebimentoRequest c = corpo.contaRecebimento();
        ResultadoSolicitacao r = iniciarPortabilidade.solicitar(new SolicitacaoPortabilidade(chave,
                corpo.beneficiarioId(), corpo.parcelas(), new ContaRecebimento(c.banco(), c.agencia(), c.conta())));
        OperacaoResponse resposta = OperacaoResponse.de(r.operacao());
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(r.replay() ? HttpStatus.OK : HttpStatus.ACCEPTED)
                .location(URI.create("/api/v1/operacoes/" + resposta.id()));
        if (r.replay()) {
            builder.header(IDEMPOTENT_REPLAYED, "true");
        }
        return builder.body(resposta);
    }
}
