package br.com.portabilidade.adapter.out.central;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.port.out.central.CentralRespostaInvalidaException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

/** T3.2 — assinatura da requisição, correlationId (D29) e verificação da resposta antes de qualquer leitura (D27). */
class HmacClientInterceptorTest {

    private static final long AGORA = 1_798_761_600L;
    private static final String TS = String.valueOf(AGORA);
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(AGORA), ZoneOffset.UTC);
    private static final byte[] CORPO = "{\"beneficiarioId\":\"12345678900\"}".getBytes(StandardCharsets.UTF_8);
    private static final byte[] RESPOSTA = "{\"protocolo\":\"PROT-1\"}".getBytes(StandardCharsets.UTF_8);

    private final HmacSigner signer = new HmacSigner("segredo-de-teste", CLOCK, Duration.ofSeconds(300));
    private final HmacClientInterceptor interceptor = new HmacClientInterceptor(signer, "plataforma-portabilidade",
            CLOCK);
    private final AtomicReference<HttpRequest> enviada = new AtomicReference<>();

    @AfterEach
    void limparMdc() {
        MDC.clear();
    }

    private static MockClientHttpRequest post(String uri) {
        MockClientHttpRequest req = new MockClientHttpRequest(HttpMethod.POST, URI.create(uri));
        req.getHeaders().add("Idempotency-Key", "chave-1");
        return req;
    }

    /** Central fake: responde assinando com a assinatura escolhida pelo teste (por padrão, a da requisição). */
    private ClientHttpRequestExecution central(HttpStatus status, byte[] corpo, String timestamp,
                                               String assinaturaRequisicaoUsada) {
        return (request, body) -> {
            enviada.set(request);
            String amarrada = assinaturaRequisicaoUsada != null ? assinaturaRequisicaoUsada
                    : request.getHeaders().getFirst("X-Signature");
            MockClientHttpResponse resp = new MockClientHttpResponse(corpo, status);
            resp.getHeaders().add("X-Timestamp", timestamp);
            resp.getHeaders().add("X-Signature", signer.assinarResposta(status.value(), timestamp, amarrada, corpo));
            return resp;
        };
    }

    private ClientHttpRequestExecution centralOk() {
        return central(HttpStatus.ACCEPTED, RESPOSTA, TS, null);
    }

    @Test
    void deveAssinarARequisicaoComPathRawQueryEIdempotencyKey() throws Exception {
        interceptor.intercept(post("http://central:8081/beneficiarios/a%20b/agenda?x=1&y=%C3%A9"), CORPO,
                centralOk());

        HttpRequest req = enviada.get();
        assertThat(req.getHeaders().getFirst("X-Key-Id")).isEqualTo("plataforma-portabilidade");
        assertThat(req.getHeaders().getFirst("X-Timestamp")).isEqualTo(TS);
        assertThat(req.getHeaders().getFirst("X-Signature")).isEqualTo(signer.assinarRequisicao("POST",
                "/beneficiarios/a%20b/agenda?x=1&y=%C3%A9", TS, "chave-1", CORPO));
        assertThat(req.getHeaders().getFirst("Idempotency-Key")).isEqualTo("chave-1");
    }

    @Test
    void deveAssinarGetSemCorpoNemIdempotencyKey() throws Exception {
        MockClientHttpRequest get = new MockClientHttpRequest(HttpMethod.GET, URI.create("http://central/convenios"));

        interceptor.intercept(get, new byte[0], central(HttpStatus.OK, "[]".getBytes(StandardCharsets.UTF_8), TS,
                null));

        assertThat(enviada.get().getHeaders().getFirst("X-Signature"))
                .isEqualTo(signer.assinarRequisicao("GET", "/convenios", TS, null, null));
    }

    @Test
    void devePropagarOCorrelationIdDoMdc() throws Exception {
        MDC.put("correlationId", "corr-123");

        interceptor.intercept(post("http://central/operacoes-portabilidade"), CORPO, centralOk());

        assertThat(enviada.get().getHeaders().getFirst("X-Correlation-Id")).isEqualTo("corr-123");
    }

    @Test
    void deveGerarCorrelationIdQuandoNaoHaNoMdc() throws Exception {
        interceptor.intercept(post("http://central/operacoes-portabilidade"), CORPO, centralOk());

        String gerado = enviada.get().getHeaders().getFirst("X-Correlation-Id");
        assertThat(gerado).isNotBlank();
        assertThat(UUID.fromString(gerado)).isNotNull();
    }

    @Test
    void deveDevolverARespostaVerificadaComOCorpoLegivel() throws Exception {
        ClientHttpResponse resp = interceptor.intercept(post("http://central/operacoes-portabilidade"), CORPO,
                centralOk());

        assertThat(resp.getStatusCode().value()).isEqualTo(202);
        assertThat(resp.getBody().readAllBytes()).isEqualTo(RESPOSTA);
    }

    @Test
    void deveDevolverErroAssinadoParaOMapperDecidir() throws Exception {
        byte[] erro = "{\"codigo\":\"CENTRAL_INDISPONIVEL\"}".getBytes(StandardCharsets.UTF_8);

        ClientHttpResponse resp = interceptor.intercept(post("http://central/operacoes-portabilidade"), CORPO,
                central(HttpStatus.SERVICE_UNAVAILABLE, erro, TS, null));

        assertThat(resp.getStatusCode().value()).isEqualTo(503);
        assertThat(resp.getBody().readAllBytes()).isEqualTo(erro);
    }

    @Test
    void deveRecusarRespostaAssinadaParaOutraRequisicao() {
        String deOutra = signer.assinarRequisicao("POST", "/operacoes-portabilidade", TS, "outra-chave", CORPO);

        assertThatThrownBy(() -> interceptor.intercept(post("http://central/operacoes-portabilidade"), CORPO,
                central(HttpStatus.ACCEPTED, RESPOSTA, TS, deOutra)))
                .isExactlyInstanceOf(CentralRespostaInvalidaException.class);
    }

    @Test
    void deveRecusarRespostaComCorpoAlteradoDepoisDaAssinatura() {
        ClientHttpRequestExecution adulterada = (request, body) -> {
            String sig = signer.assinarResposta(202, TS, request.getHeaders().getFirst("X-Signature"), RESPOSTA);
            MockClientHttpResponse resp = new MockClientHttpResponse(
                    "{\"protocolo\":\"PROT-FALSO\"}".getBytes(StandardCharsets.UTF_8), HttpStatus.ACCEPTED);
            resp.getHeaders().add("X-Timestamp", TS);
            resp.getHeaders().add("X-Signature", sig);
            return resp;
        };

        assertThatThrownBy(() -> interceptor.intercept(post("http://central/operacoes-portabilidade"), CORPO,
                adulterada)).isExactlyInstanceOf(CentralRespostaInvalidaException.class);
    }

    @Test
    void deveRecusarRespostaComTimestampForaDaJanela() {
        String velho = String.valueOf(AGORA - 301);

        assertThatThrownBy(() -> interceptor.intercept(post("http://central/operacoes-portabilidade"), CORPO,
                central(HttpStatus.ACCEPTED, RESPOSTA, velho, null)))
                .isExactlyInstanceOf(CentralRespostaInvalidaException.class)
                .hasMessageContaining("timestamp");
    }

    @Test
    void deveRecusarRespostaSemHeadersDeAssinatura() {
        ClientHttpRequestExecution semAssinatura = (request, body) -> new MockClientHttpResponse(RESPOSTA,
                HttpStatus.ACCEPTED);

        assertThatThrownBy(() -> interceptor.intercept(post("http://central/operacoes-portabilidade"), CORPO,
                semAssinatura)).isExactlyInstanceOf(CentralRespostaInvalidaException.class);
    }
}
