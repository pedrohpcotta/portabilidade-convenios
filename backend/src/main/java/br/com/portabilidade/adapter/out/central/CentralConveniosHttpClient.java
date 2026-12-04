package br.com.portabilidade.adapter.out.central;

import static br.com.portabilidade.adapter.out.central.CentralErrorMapper.exigir;

import br.com.portabilidade.application.port.out.central.AutorizacaoCentral;
import br.com.portabilidade.application.port.out.central.CentralConveniosPort;
import br.com.portabilidade.application.port.out.central.CentralIntegracaoException;
import br.com.portabilidade.application.port.out.central.CentralRespostaInvalidaException;
import br.com.portabilidade.application.port.out.central.ConvenioCentral;
import br.com.portabilidade.application.port.out.central.EnvioAceito;
import br.com.portabilidade.application.port.out.central.EnvioOperacao;
import br.com.portabilidade.application.port.out.central.ParcelaCentral;
import br.com.portabilidade.application.port.out.central.StatusCentral;
import br.com.portabilidade.domain.agenda.StatusParcela;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Client HTTP da Central (04, 06 §4). O {@link RestClient} recebido já tem os timeouts e o
 * {@link HmacClientInterceptor}, então toda resposta que chega aqui já teve a assinatura verificada. Nesta classe
 * ficam o status esperado por endpoint, a desserialização e os campos obrigatórios.
 */
public final class CentralConveniosHttpClient implements CentralConveniosPort {

    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final RestClient http;
    private final HmacSigner signer;
    private final CentralErrorMapper erros;
    private final ObjectMapper json;
    private final Duration baseDelayConsulta;

    public CentralConveniosHttpClient(RestClient http, HmacSigner signer, CentralErrorMapper erros, ObjectMapper json,
                                      Duration baseDelayConsulta) {
        this.http = Objects.requireNonNull(http, "http");
        this.signer = Objects.requireNonNull(signer, "signer");
        this.erros = Objects.requireNonNull(erros, "erros");
        this.json = Objects.requireNonNull(json, "json");
        this.baseDelayConsulta = Objects.requireNonNull(baseDelayConsulta, "baseDelayConsulta");
    }

    // ---------- DTOs do contrato (04) ----------

    record ConvenioDto(String convenioId, String nome) {
    }

    record AutorizacaoRequest(String beneficiarioId, String convenioId) {
    }

    record AutorizacaoDto(String autorizacaoId, String beneficiarioId, String convenioId, Instant criadaEm) {
    }

    record ParcelaDto(String parcelaId, String convenioId, BigDecimal valor, LocalDate dataDesconto,
                      StatusParcela status, String credorAtual) {
    }

    record ContaDto(String banco, String agencia, String conta) {
    }

    record EnvioRequest(String beneficiarioId, List<String> parcelas, String credorCessionario,
                        ContaDto contaRecebimento, String assinatura) {
    }

    record ProtocoloDto(String protocolo) {
    }

    record StatusDto(String protocolo, String status, String motivoRejeicao) {
    }

    private record Resposta(int status, HttpHeaders headers, byte[] corpo) {
    }

    // ---------- endpoints ----------

    @Override
    public List<ConvenioCentral> listarConvenios() {
        Resposta r = esperar(executar(http.get().uri("/convenios").accept(MediaType.APPLICATION_JSON)), 200);
        return erros.ler(r.corpo(), new TypeReference<List<ConvenioDto>>() { }).stream()
                .map(d -> exigir(d, "convenio"))
                .map(d -> new ConvenioCentral(exigir(d.convenioId(), "convenioId"), exigir(d.nome(), "nome")))
                .toList();
    }

    @Override
    public AutorizacaoCentral registrarAutorizacao(String beneficiarioId, String convenioId) {
        Resposta r = esperar(executar(http.post().uri("/autorizacoes")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(serializar(new AutorizacaoRequest(beneficiarioId, convenioId)))), 201);
        AutorizacaoDto d = erros.ler(r.corpo(), AutorizacaoDto.class);
        return new AutorizacaoCentral(exigir(d.autorizacaoId(), "autorizacaoId"),
                exigir(d.beneficiarioId(), "beneficiarioId"), exigir(d.convenioId(), "convenioId"),
                exigir(d.criadaEm(), "criadaEm"));
    }

    @Override
    public List<ParcelaCentral> consultarAgenda(String beneficiarioId) {
        Resposta r = esperar(executar(http.get().uri("/beneficiarios/{id}/agenda", beneficiarioId)
                .accept(MediaType.APPLICATION_JSON)), 200);
        return erros.ler(r.corpo(), new TypeReference<List<ParcelaDto>>() { }).stream()
                .map(d -> exigir(d, "parcela"))
                .map(d -> new ParcelaCentral(exigir(d.parcelaId(), "parcelaId"), exigir(d.convenioId(), "convenioId"),
                        escalaDois(exigir(d.valor(), "valor")), exigir(d.dataDesconto(), "dataDesconto"),
                        exigir(d.status(), "status"), d.credorAtual()))
                .toList();
    }

    @Override
    public EnvioAceito enviarOperacao(EnvioOperacao envio) {
        var conta = envio.conta();
        String assinatura = signer.assinarOperacao(HmacSigner.stringCanonicaOperacao(envio.beneficiarioId(),
                envio.parcelaIds(), envio.credorCessionario(), conta.banco(), conta.agencia(), conta.conta()));
        EnvioRequest corpo = new EnvioRequest(envio.beneficiarioId(), envio.parcelaIds(), envio.credorCessionario(),
                new ContaDto(conta.banco(), conta.agencia(), conta.conta()), assinatura);

        Resposta r = esperar(executar(http.post().uri("/operacoes-portabilidade")
                .header(HmacClientInterceptor.IDEMPOTENCY_KEY, envio.idempotencyKey().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(serializar(corpo))), 202);
        ProtocoloDto d = erros.ler(r.corpo(), ProtocoloDto.class);
        boolean replay = "true".equalsIgnoreCase(r.headers().getFirst(IDEMPOTENT_REPLAYED));
        return new EnvioAceito(exigir(d.protocolo(), "protocolo"), replay);
    }

    @Override
    public StatusCentral consultarStatus(String protocolo) {
        Resposta r = esperar(executar(http.get().uri("/operacoes-portabilidade/{protocolo}", protocolo)
                .accept(MediaType.APPLICATION_JSON)), 200, 204);
        if (r.status() == 204) {
            return erros.pendente(r.headers(), baseDelayConsulta);
        }
        StatusDto d = erros.ler(r.corpo(), StatusDto.class);
        exigir(d.protocolo(), "protocolo");
        return switch (exigir(d.status(), "status")) {
            case "CONFIRMADA" -> new StatusCentral.Confirmada();
            case "REJEITADA" -> new StatusCentral.Rejeitada(d.motivoRejeicao());
            default -> throw new CentralRespostaInvalidaException(
                    "Status de operação desconhecido na resposta da Central: " + d.status(), r.status(), null);
        };
    }

    // ---------- infraestrutura ----------

    private Resposta executar(RestClient.RequestHeadersSpec<?> requisicao) {
        try {
            return requisicao.exchange((req, resp) -> new Resposta(resp.getStatusCode().value(), resp.getHeaders(),
                    resp.getBody().readAllBytes()));
        } catch (CentralIntegracaoException e) {
            throw e;
        } catch (RestClientException e) {
            throw erros.deTransporte(e);
        }
    }

    private Resposta esperar(Resposta r, int... esperados) {
        if (Arrays.stream(esperados).noneMatch(s -> s == r.status())) {
            throw erros.deStatus(r.status(), r.headers(), r.corpo());
        }
        return r;
    }

    /** Serializa uma vez: os bytes assinados pelo interceptor são exatamente os bytes enviados. */
    private byte[] serializar(Object corpo) {
        try {
            return json.writeValueAsBytes(corpo);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Falha ao serializar requisição para a Central", e);
        }
    }

    private static BigDecimal escalaDois(BigDecimal valor) {
        try {
            return valor.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new CentralRespostaInvalidaException("valor com mais de duas casas decimais: " + valor, null, e);
        }
    }
}
