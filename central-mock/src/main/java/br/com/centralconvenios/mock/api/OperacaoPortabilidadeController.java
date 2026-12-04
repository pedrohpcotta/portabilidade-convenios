package br.com.centralconvenios.mock.api;

import br.com.centralconvenios.mock.security.HmacHeaders;
import br.com.centralconvenios.mock.security.HmacSigner;
import br.com.centralconvenios.mock.simulation.SimulacaoService;
import br.com.centralconvenios.mock.store.AgendaStore;
import br.com.centralconvenios.mock.store.AutorizacaoStore;
import br.com.centralconvenios.mock.store.ContaRecebimento;
import br.com.centralconvenios.mock.store.OperacaoStore;
import br.com.centralconvenios.mock.store.OperacaoStore.Aceite;
import br.com.centralconvenios.mock.store.OperacaoStore.NovaOperacao;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** {@code POST /operacoes-portabilidade} (04 §3). Ordem das validações conforme D11. */
@RestController
public class OperacaoPortabilidadeController {

    public record ContaRecebimentoRequest(@NotBlank String banco, @NotBlank String agencia, @NotBlank String conta) {
    }

    public record OperacaoRequest(
            @NotBlank @Size(max = 64) String beneficiarioId,
            @NotEmpty List<@NotBlank String> parcelas,
            @NotBlank String credorCessionario,
            @NotNull @Valid ContaRecebimentoRequest contaRecebimento,
            @NotBlank String assinatura) {

        String stringCanonica() {
            return HmacSigner.stringCanonicaOperacao(beneficiarioId, parcelas, credorCessionario,
                    contaRecebimento.banco(), contaRecebimento.agencia(), contaRecebimento.conta());
        }
    }

    public record ProtocoloResponse(String protocolo) {
    }

    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final OperacaoStore operacoes;
    private final AutorizacaoStore autorizacoes;
    private final AgendaStore agendas;
    private final HmacSigner signer;
    private final SimulacaoService simulacao;

    public OperacaoPortabilidadeController(OperacaoStore operacoes, AutorizacaoStore autorizacoes,
                                           AgendaStore agendas, HmacSigner signer, SimulacaoService simulacao) {
        this.operacoes = operacoes;
        this.autorizacoes = autorizacoes;
        this.agendas = agendas;
        this.signer = signer;
        this.simulacao = simulacao;
    }

    @PostMapping("/operacoes-portabilidade")
    public ResponseEntity<ProtocoloResponse> enviar(
            @RequestHeader(HmacHeaders.IDEMPOTENCY_KEY) String idempotencyKey,
            @Valid @RequestBody OperacaoRequest req) {
        if (idempotencyKey.isBlank()) {
            throw new CentralException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_OBRIGATORIA",
                    "Header Idempotency-Key é obrigatório.");
        }
        if (new HashSet<>(req.parcelas()).size() != req.parcelas().size()) {
            throw new CentralException(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", "Lista de parcelas com repetição.");
        }

        String stringCanonica = req.stringCanonica();
        String requestHash = HmacSigner.sha256Hex(stringCanonica.getBytes(StandardCharsets.UTF_8));

        var existente = operacoes.buscarPorChave(idempotencyKey);
        if (existente.isPresent()) {
            if (!existente.get().requestHash().equals(requestHash)) {
                throw OperacaoStore.chaveReutilizada();
            }
            return resposta(new Aceite(existente.get().protocolo(), true));
        }

        if (!signer.verificarOperacao(stringCanonica, req.assinatura())) {
            throw new CentralException(HttpStatus.UNPROCESSABLE_ENTITY, "ASSINATURA_OPERACAO_INVALIDA",
                    "Assinatura dos campos da operação não confere.");
        }
        List<String> convenios = autorizacoes.convenioIdsAutorizados(req.beneficiarioId());
        if (convenios.isEmpty()) {
            throw new CentralException(HttpStatus.FORBIDDEN, "AUTORIZACAO_NAO_ENCONTRADA",
                    "Beneficiário sem autorização registrada na Central.");
        }
        agendas.agenda(req.beneficiarioId(), convenios);

        ContaRecebimentoRequest conta = req.contaRecebimento();
        Aceite aceite = operacoes.aceitar(new NovaOperacao(idempotencyKey, requestHash, req.beneficiarioId(),
                req.parcelas(), req.credorCessionario(),
                new ContaRecebimento(conta.banco(), conta.agencia(), conta.conta())), simulacao::decidir);
        return resposta(aceite);
    }

    private static ResponseEntity<ProtocoloResponse> resposta(Aceite aceite) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.ACCEPTED);
        if (aceite.replay()) {
            builder.header(IDEMPOTENT_REPLAYED, "true");
        }
        return builder.body(new ProtocoloResponse(aceite.protocolo()));
    }
}
