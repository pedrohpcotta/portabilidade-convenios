package br.com.centralconvenios.mock.api;

import br.com.centralconvenios.mock.security.HmacHeaders;
import br.com.centralconvenios.mock.security.HmacSigner;
import br.com.centralconvenios.mock.simulation.CenarioDeterministico;
import br.com.centralconvenios.mock.simulation.EndpointSimulado;
import br.com.centralconvenios.mock.simulation.Falha;
import br.com.centralconvenios.mock.simulation.SimulacaoService;
import br.com.centralconvenios.mock.store.AgendaStore;
import br.com.centralconvenios.mock.store.AutorizacaoStore;
import br.com.centralconvenios.mock.store.ContaRecebimento;
import br.com.centralconvenios.mock.store.OperacaoMock;
import br.com.centralconvenios.mock.store.OperacaoStore;
import br.com.centralconvenios.mock.store.OperacaoStore.Aceite;
import br.com.centralconvenios.mock.store.OperacaoStore.NovaOperacao;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

    public record StatusOperacaoResponse(String protocolo, OperacaoMock.Status status, String motivoRejeicao) {
    }

    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";
    /** Cenário INVALIDA: quantas consultas de status saem com assinatura errada antes da correta. */
    static final int CONSULTAS_INVALIDAS = 2;

    private final OperacaoStore operacoes;
    private final AutorizacaoStore autorizacoes;
    private final AgendaStore agendas;
    private final HmacSigner signer;
    private final SimulacaoService simulacao;
    private final SimulacaoHttp simulacaoHttp;
    private final Clock clock;

    public OperacaoPortabilidadeController(OperacaoStore operacoes, AutorizacaoStore autorizacoes,
                                           AgendaStore agendas, HmacSigner signer, SimulacaoService simulacao,
                                           SimulacaoHttp simulacaoHttp, Clock clock) {
        this.operacoes = operacoes;
        this.autorizacoes = autorizacoes;
        this.agendas = agendas;
        this.signer = signer;
        this.simulacao = simulacao;
        this.simulacaoHttp = simulacaoHttp;
        this.clock = clock;
    }

    /** {@code GET /operacoes-portabilidade/{protocolo}} (04 §4): 204 + Retry-After enquanto pendente (D10). */
    @GetMapping("/operacoes-portabilidade/{protocolo}")
    public ResponseEntity<StatusOperacaoResponse> consultar(@PathVariable String protocolo,
                                                            HttpServletRequest request) {
        OperacaoMock operacao = operacoes.buscarPorProtocolo(protocolo)
                .orElseThrow(() -> new CentralException(HttpStatus.NOT_FOUND, "PROTOCOLO_NAO_ENCONTRADO",
                        "Protocolo não encontrado: " + protocolo));
        if (CenarioDeterministico.de(operacao.beneficiarioId()) == CenarioDeterministico.INVALIDA) {
            if (operacoes.registrarConsulta(protocolo) <= CONSULTAS_INVALIDAS) {
                simulacaoHttp.corromperAssinatura(request);
            }
        } else {
            simulacaoHttp.aplicarAntesDeProcessar(
                    simulacao.sortearFalha(EndpointSimulado.STATUS_OPERACAO, operacao.beneficiarioId()), request);
        }
        if (operacao.pendente()) {
            return ResponseEntity.noContent()
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSegundos(operacao)))
                    .build();
        }
        return ResponseEntity.ok(new StatusOperacaoResponse(operacao.protocolo(), operacao.status(),
                operacao.motivoRejeicao()));
    }

    /** {@code ceil(segundos até confirmarEm)}, limitado a [1, 5] (D10). */
    private long retryAfterSegundos(OperacaoMock operacao) {
        long restanteMs = Duration.between(clock.instant(), operacao.decisao().confirmarEm()).toMillis();
        long segundos = Math.ceilDiv(restanteMs, 1000L);
        return Math.clamp(segundos, 1L, 5L);
    }

    @PostMapping("/operacoes-portabilidade")
    public ResponseEntity<ProtocoloResponse> enviar(
            @RequestHeader(HmacHeaders.IDEMPOTENCY_KEY) String idempotencyKey,
            @Valid @RequestBody OperacaoRequest req,
            HttpServletRequest request) {
        if (idempotencyKey.isBlank()) {
            throw new CentralException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_OBRIGATORIA",
                    "Header Idempotency-Key é obrigatório.");
        }
        if (new HashSet<>(req.parcelas()).size() != req.parcelas().size()) {
            throw new CentralException(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", "Lista de parcelas com repetição.");
        }

        CenarioDeterministico cenario = CenarioDeterministico.de(req.beneficiarioId());
        if (cenario == CenarioDeterministico.INDISP) {
            throw new CentralException(HttpStatus.SERVICE_UNAVAILABLE, "CENTRAL_INDISPONIVEL",
                    "Central de Convênios indisponível (cenário INDISP).");
        }
        if (cenario == CenarioDeterministico.RECUSA) {
            throw new CentralException(HttpStatus.UNPROCESSABLE_ENTITY, "PARCELA_INDISPONIVEL",
                    "Parcela indisponível para portabilidade (cenário RECUSA).");
        }
        Falha falha = simulacao.sortearFalha(EndpointSimulado.ENVIO_OPERACAO, req.beneficiarioId());
        if (simulacaoHttp.aplicarAntesDeProcessar(falha, request)) {
            // Resposta inválida sem processar (D9): um protocolo qualquer, com assinatura que não confere.
            return resposta(new Aceite("PROT-" + UUID.randomUUID(), false));
        }

        Aceite aceite = processar(idempotencyKey, req);
        if (falha == Falha.TIMEOUT_APOS_PROCESSAR || (cenario == CenarioDeterministico.TIMEOUT && !aceite.replay())) {
            simulacaoHttp.pausar();
        }
        return resposta(aceite);
    }

    private Aceite processar(String idempotencyKey, OperacaoRequest req) {
        String stringCanonica = req.stringCanonica();
        String requestHash = HmacSigner.sha256Hex(stringCanonica.getBytes(StandardCharsets.UTF_8));

        var existente = operacoes.buscarPorChave(idempotencyKey);
        if (existente.isPresent()) {
            if (!existente.get().requestHash().equals(requestHash)) {
                throw OperacaoStore.chaveReutilizada();
            }
            return new Aceite(existente.get().protocolo(), true);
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
        return operacoes.aceitar(new NovaOperacao(idempotencyKey, requestHash, req.beneficiarioId(),
                req.parcelas(), req.credorCessionario(),
                new ContaRecebimento(conta.banco(), conta.agencia(), conta.conta())),
                () -> simulacao.decidir(req.beneficiarioId()));
    }

    private static ResponseEntity<ProtocoloResponse> resposta(Aceite aceite) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.ACCEPTED);
        if (aceite.replay()) {
            builder.header(IDEMPOTENT_REPLAYED, "true");
        }
        return builder.body(new ProtocoloResponse(aceite.protocolo()));
    }
}
