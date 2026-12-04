package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** T4.6 — CORS para o frontend (05, D41), Swagger navegável e 404 de rota com correlationId (D40). */
class CorsESwaggerApiTest extends ApiTestBase {

    private Resposta preflight(String origem) {
        return chamar(HttpMethod.OPTIONS, "/api/v1/operacoes", null, Map.of(
                "Origin", origem,
                "Access-Control-Request-Method", "POST",
                "Access-Control-Request-Headers", "content-type,idempotency-key,x-correlation-id"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost:5173", "http://localhost:3000"})
    void preflightDoFrontendEPermitidoComOsHeadersDaApi(String origem) {
        Resposta r = preflight(origem);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Access-Control-Allow-Origin")).isEqualTo(origem);
        assertThat(r.header("Access-Control-Allow-Methods")).contains("POST");
        assertThat(r.header("Access-Control-Allow-Headers").toLowerCase())
                .contains("content-type", "idempotency-key", "x-correlation-id");
    }

    @Test
    void origemDesconhecidaNaoPassaNoPreflight() {
        Resposta r = preflight("http://site-malicioso.example");

        assertThat(r.status()).isEqualTo(403);
        assertThat(r.header("Access-Control-Allow-Origin")).isNull();
    }

    @Test
    void respostaExpoeOsHeadersQueOFrontendLe() {
        Resposta r = chamar(HttpMethod.GET, "/api/v1/autorizacoes?beneficiarioId=" + BENEFICIARIO, null,
                Map.of("Origin", "http://localhost:5173"));

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Access-Control-Allow-Origin")).isEqualTo("http://localhost:5173");
        assertThat(r.header("Access-Control-Expose-Headers"))
                .contains("X-Correlation-Id", "Location", "Idempotent-Replayed");
    }

    @Test
    void openApiDescreveTodosOsEndpointsDaApi() {
        Resposta r = get("/v3/api-docs");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.corpo().get("info").get("title").asText()).contains("Portabilidade");
        List<String> paths = new java.util.ArrayList<>();
        r.corpo().get("paths").fieldNames().forEachRemaining(paths::add);
        assertThat(paths).contains("/api/v1/convenios", "/api/v1/autorizacoes",
                "/api/v1/beneficiarios/{beneficiarioId}/agenda", "/api/v1/operacoes", "/api/v1/operacoes/{id}",
                "/api/v1/operacoes/{id}/eventos", "/api/v1/carteira");
    }

    @Test
    void swaggerUiENavegavel() {
        Resposta redirect = get("/swagger-ui.html");
        assertThat(redirect.status()).isEqualTo(302);
        assertThat(redirect.header("Location")).endsWith("/swagger-ui/index.html");

        Resposta ui = chamar(HttpMethod.GET, "/swagger-ui/index.html", null, Map.of());
        assertThat(ui.status()).isEqualTo(200);
        assertThat(ui.header("Content-Type")).startsWith("text/html");
    }

    @Test
    void rotaInexistenteDevolve404ComCorrelationId() {
        Resposta r = chamar(HttpMethod.GET, "/api/v1/rota-que-nao-existe", null,
                Map.of("X-Correlation-Id", "corr-404"));

        assertThat(r.status()).isEqualTo(404);
        assertThat(r.header("X-Correlation-Id")).isEqualTo("corr-404");
        assertThat(r.corpo().get("correlationId").asText()).isEqualTo("corr-404");
    }
}
