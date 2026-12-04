package br.com.portabilidade.adapter.out.central;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.adapter.out.central.AssinaturaResponseTransformer.Modo;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.time.Clock;
import java.time.Duration;

/**
 * WireMock que responde como a Central, com respostas assinadas dinamicamente (08 §WireMock). Os métodos seguem
 * a lista da spec 08; {@link #verificarRequisicoesAssinadas()} confere as requisições que o client mandou.
 */
final class CentralStub {

    static final String SECRET = "segredo-do-stub";
    static final String KEY_ID = "plataforma-portabilidade";
    static final HmacSigner SIGNER = new HmacSigner(SECRET, Clock.systemUTC(), Duration.ofSeconds(300));
    static final String ENVIO = "/operacoes-portabilidade";
    static final int DELAY_MAIOR_QUE_READ_TIMEOUT_MS = 5_000;

    private final WireMockExtension wm;

    CentralStub(WireMockExtension wm) {
        this.wm = wm;
    }

    static AssinaturaResponseTransformer transformer() {
        return new AssinaturaResponseTransformer(SIGNER);
    }

    // ---------- genéricos ----------

    void responder(MappingBuilder requisicao, ResponseDefinitionBuilder resposta, Modo modo) {
        wm.stubFor(requisicao.willReturn(resposta.withTransformerParameter(AssinaturaResponseTransformer.PARAMETRO,
                modo.name())));
    }

    void responder(MappingBuilder requisicao, ResponseDefinitionBuilder resposta) {
        responder(requisicao, resposta, Modo.VALIDA);
    }

    static ResponseDefinitionBuilder json(int status, String corpo) {
        return aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(corpo);
    }

    static String erro(String codigo) {
        return "{\"codigo\":\"" + codigo + "\",\"mensagem\":\"Mensagem da Central.\"}";
    }

    // ---------- endpoints ----------

    void conveniosRetorna(String corpo) {
        responder(get("/convenios"), json(200, corpo));
    }

    void autorizacaoRetorna(String corpo) {
        responder(post("/autorizacoes"), json(201, corpo));
    }

    void agendaRetorna(String beneficiarioId, String corpo) {
        responder(get("/beneficiarios/" + beneficiarioId + "/agenda"), json(200, corpo));
    }

    void envioAceita(String protocolo) {
        responder(post(ENVIO), json(202, "{\"protocolo\":\"" + protocolo + "\"}"));
    }

    void envioAceitaComoReplay(String protocolo) {
        responder(post(ENVIO), json(202, "{\"protocolo\":\"" + protocolo + "\"}")
                .withHeader("Idempotent-Replayed", "true"));
    }

    void envioFalha(int status) {
        envioFalha(status, erro("ERRO_SIMULADO"));
    }

    void envioFalha(int status, String corpo) {
        responder(post(ENVIO), json(status, corpo));
    }

    /** 1ª chamada: a Central aceita, mas demora mais que o read-timeout; 2ª: replay com o mesmo protocolo. */
    void envioTimeoutDepoisAceita(String protocolo) {
        String corpo = "{\"protocolo\":\"" + protocolo + "\"}";
        responder(post(ENVIO).inScenario("timeout").whenScenarioStateIs(STARTED).willSetStateTo("aceita"),
                json(202, corpo).withFixedDelay(DELAY_MAIOR_QUE_READ_TIMEOUT_MS));
        responder(post(ENVIO).inScenario("timeout").whenScenarioStateIs("aceita"),
                json(202, corpo).withHeader("Idempotent-Replayed", "true"));
    }

    void statusPendente(String protocolo, String retryAfter) {
        ResponseDefinitionBuilder resposta = aResponse().withStatus(204);
        if (retryAfter != null) {
            resposta = resposta.withHeader("Retry-After", retryAfter);
        }
        responder(get(ENVIO + "/" + protocolo), resposta);
    }

    void statusConfirmada(String protocolo) {
        responder(get(ENVIO + "/" + protocolo), json(200,
                "{\"protocolo\":\"" + protocolo + "\",\"status\":\"CONFIRMADA\",\"motivoRejeicao\":null}"));
    }

    void statusRejeitada(String protocolo, String motivo) {
        responder(get(ENVIO + "/" + protocolo), json(200,
                "{\"protocolo\":\"" + protocolo + "\",\"status\":\"REJEITADA\",\"motivoRejeicao\":\"" + motivo
                        + "\"}"));
    }

    void respostaComAssinaturaInvalida() {
        responder(post(ENVIO), json(202, "{\"protocolo\":\"PROT-1\"}"), Modo.CORROMPIDA);
    }

    void respostaAssinadaParaOutraRequisicao() {
        responder(post(ENVIO), json(202, "{\"protocolo\":\"PROT-1\"}"), Modo.OUTRA_REQUISICAO);
    }

    // ---------- verificação do que o client mandou ----------

    /**
     * Toda requisição recebida veio assinada corretamente (o stub refaz o HMAC com o path/query raw, o corpo e a
     * Idempotency-Key recebidos) e com X-Key-Id, X-Correlation-Id e, no envio, Idempotency-Key.
     */
    void verificarRequisicoesAssinadas() {
        wm.verify(0, anyRequestedFor(anyUrl()).withoutHeader("X-Key-Id"));
        wm.verify(0, anyRequestedFor(anyUrl()).withoutHeader("X-Timestamp"));
        wm.verify(0, anyRequestedFor(anyUrl()).withoutHeader("X-Signature"));
        wm.verify(0, anyRequestedFor(anyUrl()).withoutHeader("X-Correlation-Id"));
        wm.verify(0, postRequestedFor(urlEqualTo(ENVIO)).withoutHeader("Idempotency-Key"));
        for (ServeEvent evento : wm.getAllServeEvents()) {
            LoggedRequest req = evento.getRequest();
            assertThat(req.getHeader("X-Key-Id")).isEqualTo(KEY_ID);
            assertThat(req.getHeader("X-Correlation-Id")).isNotBlank();
            assertThat(SIGNER.verificarRequisicao(req.getMethod().getName(), req.getUrl(), req.getHeader("X-Timestamp"),
                    req.containsHeader("Idempotency-Key") ? req.getHeader("Idempotency-Key") : null, req.getBody(),
                    req.getHeader("X-Signature")))
                    .as("assinatura de %s %s", req.getMethod(), req.getUrl()).isTrue();
        }
    }
}
