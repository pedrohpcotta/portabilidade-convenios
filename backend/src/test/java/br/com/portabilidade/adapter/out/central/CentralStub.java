package br.com.portabilidade.adapter.out.central;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.adapter.out.central.AssinaturaResponseTransformer.Modo;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.client.ScenarioMappingBuilder;
import com.github.tomakehurst.wiremock.junit.Stubbing;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import br.com.portabilidade.support.RelogioAjustavel;
import java.time.Duration;
import java.util.UUID;

/**
 * WireMock que responde como a Central, com respostas assinadas dinamicamente (08 §WireMock). Os métodos seguem
 * a lista da spec 08; {@link #verificarRequisicoesAssinadas()} confere as requisições que o client mandou.
 */
public final class CentralStub {

    public static final String SECRET = "segredo-do-stub";
    public static final String KEY_ID = "plataforma-portabilidade";
    /** Relógio do stub: o do sistema, ou o MutableClock do backend nos testes que avançam o tempo (D51). */
    public static final RelogioAjustavel RELOGIO = new RelogioAjustavel();
    public static final HmacSigner SIGNER = new HmacSigner(SECRET, RELOGIO, Duration.ofSeconds(300));
    /**
     * Confere o HMAC das requisições ao fim do teste. Sem janela de tempo: num teste que avança o relógio, as primeiras
     * requisições ficam "velhas" no fim; a janela anti-replay é testada no client (U-06).
     */
    private static final HmacSigner VERIFICADOR = new HmacSigner(SECRET, RELOGIO, Duration.ofDays(36_500));
    public static final String ENVIO = "/operacoes-portabilidade";
    public static final int DELAY_MAIOR_QUE_READ_TIMEOUT_MS = 5_000;

    private final Stubbing wm;

    /** Aceita a WireMockExtension (testes do client) ou o WireMockServer compartilhado (testes de API). */
    public CentralStub(Stubbing wm) {
        this.wm = wm;
    }

    public static AssinaturaResponseTransformer transformer() {
        return new AssinaturaResponseTransformer(SIGNER, RELOGIO);
    }

    // ---------- genéricos ----------

    public void responder(MappingBuilder requisicao, ResponseDefinitionBuilder resposta, Modo modo) {
        wm.stubFor(requisicao.willReturn(resposta.withTransformerParameter(AssinaturaResponseTransformer.PARAMETRO,
                modo.name())));
    }

    public void responder(MappingBuilder requisicao, ResponseDefinitionBuilder resposta) {
        responder(requisicao, resposta, Modo.VALIDA);
    }

    public static ResponseDefinitionBuilder json(int status, String corpo) {
        return aResponse().withStatus(status).withHeader("Content-Type", "application/json").withBody(corpo);
    }

    public static String erro(String codigo) {
        return "{\"codigo\":\"" + codigo + "\",\"mensagem\":\"Mensagem da Central.\"}";
    }

    // ---------- endpoints ----------

    public void conveniosRetorna(String corpo) {
        responder(get("/convenios"), json(200, corpo));
    }

    public void autorizacaoRetorna(String corpo) {
        responder(post("/autorizacoes"), json(201, corpo));
    }

    public void agendaRetorna(String beneficiarioId, String corpo) {
        responder(get("/beneficiarios/" + beneficiarioId + "/agenda"), json(200, corpo));
    }

    public void envioAceita(String protocolo) {
        responder(post(ENVIO), json(202, "{\"protocolo\":\"" + protocolo + "\"}"));
    }

    /** 202 só para o envio com esta Idempotency-Key (o id da operação). */
    public void envioAceitaPara(UUID operacaoId, String protocolo) {
        responder(post(ENVIO).withHeader("Idempotency-Key", equalTo(operacaoId.toString())),
                json(202, "{\"protocolo\":\"" + protocolo + "\"}"));
    }

    /** Como {@link #envioAceitaPara}, mas a Central demora {@code atrasoMs} (deixa dois workers se sobreporem). */
    public void envioAceitaParaComAtraso(UUID operacaoId, String protocolo, int atrasoMs) {
        responder(post(ENVIO).withHeader("Idempotency-Key", equalTo(operacaoId.toString())),
                json(202, "{\"protocolo\":\"" + protocolo + "\"}").withFixedDelay(atrasoMs));
    }

    public void statusPendenteComAtraso(String protocolo, String retryAfter, int atrasoMs) {
        responder(get(ENVIO + "/" + protocolo),
                aResponse().withStatus(204).withHeader("Retry-After", retryAfter).withFixedDelay(atrasoMs));
    }

    public void envioAceitaComoReplay(String protocolo) {
        responder(post(ENVIO), json(202, "{\"protocolo\":\"" + protocolo + "\"}")
                .withHeader("Idempotent-Replayed", "true"));
    }

    public void envioFalha(int status) {
        envioFalha(status, erro("ERRO_SIMULADO"));
    }

    public void envioFalha(int status, String corpo) {
        responder(post(ENVIO), json(status, corpo));
    }

    public void envioFalhaComRetryAfter(int status, String retryAfter) {
        responder(post(ENVIO), json(status, erro("CENTRAL_INDISPONIVEL")).withHeader("Retry-After", retryAfter));
    }

    /** 1ª chamada: a Central aceita, mas demora mais que o read-timeout; 2ª: replay com o mesmo protocolo. */
    public void envioTimeoutDepoisAceita(String protocolo) {
        String corpo = "{\"protocolo\":\"" + protocolo + "\"}";
        responder(post(ENVIO).inScenario("timeout").whenScenarioStateIs(STARTED).willSetStateTo("aceita"),
                json(202, corpo).withFixedDelay(DELAY_MAIOR_QUE_READ_TIMEOUT_MS));
        responder(post(ENVIO).inScenario("timeout").whenScenarioStateIs("aceita"),
                json(202, corpo).withHeader("Idempotent-Replayed", "true"));
    }

    public void statusPendente(String protocolo, String retryAfter) {
        ResponseDefinitionBuilder resposta = aResponse().withStatus(204);
        if (retryAfter != null) {
            resposta = resposta.withHeader("Retry-After", retryAfter);
        }
        responder(get(ENVIO + "/" + protocolo), resposta);
    }

    /**
     * Respostas do GET de status em sequência (scenario do WireMock); a última se repete. Cada item é uma resposta
     * já montada com {@link #pendente}, {@link #confirmada} ou {@link #rejeitada}, e o modo de assinatura.
     */
    public void statusEmSequencia(String protocolo, RespostaStatus... respostas) {
        String cenario = "status-" + protocolo;
        for (int i = 0; i < respostas.length; i++) {
            String estado = i == 0 ? STARTED : "passo-" + i;
            ScenarioMappingBuilder req = get(ENVIO + "/" + protocolo).inScenario(cenario).whenScenarioStateIs(estado);
            if (i < respostas.length - 1) {
                req = req.willSetStateTo("passo-" + (i + 1));
            }
            responder(req, respostas[i].resposta(), respostas[i].modo());
        }
    }

    public record RespostaStatus(ResponseDefinitionBuilder resposta, Modo modo) {
        public RespostaStatus assinaturaInvalida() {
            return new RespostaStatus(resposta, Modo.CORROMPIDA);
        }
    }

    public static RespostaStatus pendente(String retryAfter) {
        return new RespostaStatus(aResponse().withStatus(204).withHeader("Retry-After", retryAfter), Modo.VALIDA);
    }

    public static RespostaStatus confirmada(String protocolo) {
        return new RespostaStatus(json(200, "{\"protocolo\":\"" + protocolo
                + "\",\"status\":\"CONFIRMADA\",\"motivoRejeicao\":null}"), Modo.VALIDA);
    }

    public static RespostaStatus rejeitada(String protocolo, String motivo) {
        return new RespostaStatus(json(200, "{\"protocolo\":\"" + protocolo
                + "\",\"status\":\"REJEITADA\",\"motivoRejeicao\":\"" + motivo + "\"}"), Modo.VALIDA);
    }

    public void statusConfirmada(String protocolo) {
        responder(get(ENVIO + "/" + protocolo), json(200,
                "{\"protocolo\":\"" + protocolo + "\",\"status\":\"CONFIRMADA\",\"motivoRejeicao\":null}"));
    }

    public void statusRejeitada(String protocolo, String motivo) {
        responder(get(ENVIO + "/" + protocolo), json(200,
                "{\"protocolo\":\"" + protocolo + "\",\"status\":\"REJEITADA\",\"motivoRejeicao\":\"" + motivo
                        + "\"}"));
    }

    public void respostaComAssinaturaInvalida() {
        responder(post(ENVIO), json(202, "{\"protocolo\":\"PROT-1\"}"), Modo.CORROMPIDA);
    }

    public void respostaAssinadaParaOutraRequisicao() {
        responder(post(ENVIO), json(202, "{\"protocolo\":\"PROT-1\"}"), Modo.OUTRA_REQUISICAO);
    }

    public void conveniosFalha(int status) {
        responder(get("/convenios"), json(status, erro("CENTRAL_INDISPONIVEL")));
    }

    public void autorizacaoFalha(int status) {
        responder(post("/autorizacoes"), json(status, erro("CENTRAL_INDISPONIVEL")));
    }

    /** POST /autorizacoes que demora mais que o read-timeout. */
    public void autorizacaoLenta(String corpo) {
        responder(post("/autorizacoes"), json(201, corpo).withFixedDelay(DELAY_MAIOR_QUE_READ_TIMEOUT_MS));
    }

    public void agendaFalha(String beneficiarioId, int status, String corpo) {
        responder(get("/beneficiarios/" + beneficiarioId + "/agenda"), json(status, corpo));
    }

    /** Agenda que demora mais que o read-timeout. */
    public void agendaLenta(String beneficiarioId, String corpo) {
        responder(get("/beneficiarios/" + beneficiarioId + "/agenda"),
                json(200, corpo).withFixedDelay(DELAY_MAIOR_QUE_READ_TIMEOUT_MS));
    }

    public void agendaComAssinaturaInvalida(String beneficiarioId, String corpo) {
        responder(get("/beneficiarios/" + beneficiarioId + "/agenda"), json(200, corpo), Modo.CORROMPIDA);
    }

    // ---------- verificação do que o client mandou ----------

    /**
     * Toda requisição recebida veio assinada corretamente (o stub refaz o HMAC com o path/query raw, o corpo e a
     * Idempotency-Key recebidos) e com X-Key-Id, X-Correlation-Id e, no envio, Idempotency-Key.
     */
    public void verificarRequisicoesAssinadas() {
        wm.verify(0, anyRequestedFor(anyUrl()).withoutHeader("X-Key-Id"));
        wm.verify(0, anyRequestedFor(anyUrl()).withoutHeader("X-Timestamp"));
        wm.verify(0, anyRequestedFor(anyUrl()).withoutHeader("X-Signature"));
        wm.verify(0, anyRequestedFor(anyUrl()).withoutHeader("X-Correlation-Id"));
        wm.verify(0, postRequestedFor(urlEqualTo(ENVIO)).withoutHeader("Idempotency-Key"));
        for (ServeEvent evento : wm.getAllServeEvents()) {
            LoggedRequest req = evento.getRequest();
            assertThat(req.getHeader("X-Key-Id")).isEqualTo(KEY_ID);
            assertThat(req.getHeader("X-Correlation-Id")).isNotBlank();
            assertThat(VERIFICADOR.verificarRequisicao(req.getMethod().getName(), req.getUrl(), req.getHeader("X-Timestamp"),
                    req.containsHeader("Idempotency-Key") ? req.getHeader("Idempotency-Key") : null, req.getBody(),
                    req.getHeader("X-Signature")))
                    .as("assinatura de %s %s", req.getMethod(), req.getUrl()).isTrue();
        }
    }
}
