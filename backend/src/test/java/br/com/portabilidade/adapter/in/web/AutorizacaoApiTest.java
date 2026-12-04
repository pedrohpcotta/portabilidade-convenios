package br.com.portabilidade.adapter.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** T4.2 — RF-01 (opt-in), I-14 e GET /convenios com cache (05 §Convênios, §Autorizações). */
class AutorizacaoApiTest extends ApiTestBase {

    private static final String AUTORIZACAO_CENTRAL = """
            {"autorizacaoId":"AUT-123","beneficiarioId":"12345678900","convenioId":"CONV-001",
             "criadaEm":"2026-12-03T22:00:00Z"}""";

    private static Map<String, Object> optIn(Object aceite) {
        Map<String, Object> corpo = new java.util.LinkedHashMap<>();
        corpo.put("beneficiarioId", BENEFICIARIO);
        corpo.put("convenioId", "CONV-001");
        corpo.put("aceiteTermo", aceite);
        return corpo;
    }

    // ---------- convênios ----------

    @Test
    void deveRepassarOsConveniosDaCentralComCacheEmMemoria() {
        stub.conveniosRetorna(CONVENIOS);

        Resposta primeira = get("/api/v1/convenios");
        Resposta segunda = get("/api/v1/convenios");

        assertThat(primeira.status()).isEqualTo(200);
        assertThat(primeira.corpo()).hasSize(2);
        assertThat(primeira.corpo().get(0).get("convenioId").asText()).isEqualTo("CONV-001");
        assertThat(primeira.corpo().get(0).get("nome").asText()).isEqualTo("Governo do Estado — Servidores");
        assertThat(segunda.corpo()).isEqualTo(primeira.corpo());
        wm.verify(1, getRequestedFor(urlEqualTo("/convenios")));
    }

    @Test
    void conveniosComCentralForaDevolve503() {
        stub.conveniosFalha(503);

        Resposta r = get("/api/v1/convenios");

        assertThat(r.status()).isEqualTo(503);
        assertThat(r.corpo().get("code").asText()).isEqualTo("CENTRAL_INDISPONIVEL");
        assertThat(r.corpo().get("correlationId").asText()).isEqualTo(r.header("X-Correlation-Id"));
    }

    // ---------- opt-in ----------

    @Test
    void deveRegistrarAutorizacaoNaCentralEPersistirAEvidencia() {
        stub.conveniosRetorna(CONVENIOS);
        stub.autorizacaoRetorna(AUTORIZACAO_CENTRAL);
        Instant antes = Instant.now();

        Resposta r = post("/api/v1/autorizacoes", optIn(true));

        assertThat(r.status()).isEqualTo(201);
        assertThat(UUID.fromString(r.corpo().get("id").asText())).isNotNull();
        assertThat(r.corpo().get("autorizacaoCentralId").asText()).isEqualTo("AUT-123");
        assertThat(r.corpo().get("beneficiarioId").asText()).isEqualTo(BENEFICIARIO);
        assertThat(r.corpo().get("convenioId").asText()).isEqualTo("CONV-001");
        assertThat(r.corpo().get("termoVersao").asText()).isEqualTo("v1");
        assertThat(r.corpo().get("canal").asText()).isEqualTo("WEB");
        Instant aceitoEm = Instant.parse(r.corpo().get("aceitoEm").asText());
        assertThat(aceitoEm).isBetween(antes.minusSeconds(1), Instant.now().plusSeconds(1));
        assertThat(r.corpo().get("aceitoEm").asText()).endsWith("Z");

        Map<String, Object> linha = jdbc.queryForMap("select * from autorizacao");
        assertThat(linha.get("id").toString()).isEqualTo(r.corpo().get("id").asText());
        assertThat(linha).containsEntry("autorizacao_central_id", "AUT-123")
                .containsEntry("termo_versao", "v1").containsEntry("canal", "WEB").containsEntry("status", "ATIVA");
        wm.verify(1, postRequestedFor(urlEqualTo("/autorizacoes")));
    }

    @Test
    void optInExistenteDevolve200ComOMesmoRegistroSemChamarACentral() {
        stub.conveniosRetorna(CONVENIOS);
        stub.autorizacaoRetorna(AUTORIZACAO_CENTRAL);
        Resposta primeira = post("/api/v1/autorizacoes", optIn(true));

        Resposta segunda = post("/api/v1/autorizacoes", optIn(true));

        assertThat(segunda.status()).isEqualTo(200);
        assertThat(segunda.corpo()).isEqualTo(primeira.corpo());
        assertThat(contar("autorizacao")).isEqualTo(1);
        wm.verify(1, postRequestedFor(urlEqualTo("/autorizacoes")));
    }

    @Test
    void semAceiteDoTermoDevolve400SemChamarACentral() {
        for (Object aceite : new Object[] {false, null}) {
            Resposta r = post("/api/v1/autorizacoes", optIn(aceite));

            assertThat(r.status()).isEqualTo(400);
            assertThat(r.corpo().get("code").asText()).isEqualTo("ACEITE_TERMO_OBRIGATORIO");
        }
        assertThat(contar("autorizacao")).isZero();
        wm.verify(0, postRequestedFor(urlEqualTo("/autorizacoes")));
    }

    @Test
    void corpoInvalidoDevolveValidacao() {
        Resposta r = post("/api/v1/autorizacoes", Map.of("beneficiarioId", "", "aceiteTermo", true));

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.corpo().get("code").asText()).isEqualTo("VALIDACAO");
        assertThat(r.corpo().get("errors").findValuesAsText("field"))
                .containsExactlyInAnyOrder("beneficiarioId", "convenioId");
    }

    @Test
    void convenioInexistenteDevolve400NoCampoSemChamarOPostDaCentral() {
        stub.conveniosRetorna(CONVENIOS);

        Resposta r = post("/api/v1/autorizacoes",
                Map.of("beneficiarioId", BENEFICIARIO, "convenioId", "CONV-999", "aceiteTermo", true));

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.corpo().get("code").asText()).isEqualTo("VALIDACAO");
        assertThat(r.corpo().get("errors").get(0).get("field").asText()).isEqualTo("convenioId");
        wm.verify(0, postRequestedFor(urlEqualTo("/autorizacoes")));
    }

    /** I-14: falha da Central no opt-in → erro mapeado e nada persistido (CA-01.5). */
    @Test
    void optInComCentralForaDoArNaoPersisteNada() {
        stub.conveniosRetorna(CONVENIOS);
        stub.autorizacaoFalha(503);

        Resposta r = post("/api/v1/autorizacoes", optIn(true));

        assertThat(r.status()).isEqualTo(503);
        assertThat(r.corpo().get("code").asText()).isEqualTo("CENTRAL_INDISPONIVEL");
        assertThat(r.corpo().get("correlationId").asText()).isEqualTo(r.header("X-Correlation-Id"));
        assertThat(contar("autorizacao")).isZero();
    }

    /** I-14 (variante): timeout da Central no opt-in → 504 e nada persistido. */
    @Test
    void optInComTimeoutDaCentralNaoPersisteNada() {
        stub.conveniosRetorna(CONVENIOS);
        stub.autorizacaoLenta(AUTORIZACAO_CENTRAL);

        Resposta r = post("/api/v1/autorizacoes", optIn(true));

        assertThat(r.status()).isEqualTo(504);
        assertThat(r.corpo().get("code").asText()).isEqualTo("CENTRAL_TIMEOUT");
        assertThat(contar("autorizacao")).isZero();
    }

    @Test
    void optInConcorrenteDoMesmoParGravaUmaUnicaAutorizacao() throws Exception {
        stub.conveniosRetorna(CONVENIOS);
        stub.autorizacaoRetorna(AUTORIZACAO_CENTRAL);
        get("/api/v1/convenios"); // aquece o cache para as duas threads irem direto à Central
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Resposta>> futuros = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futuros.add(pool.submit(() -> {
                    largada.await();
                    return post("/api/v1/autorizacoes", optIn(true));
                }));
            }
            largada.countDown();
            List<Resposta> respostas = new ArrayList<>();
            for (Future<Resposta> f : futuros) {
                respostas.add(f.get(30, TimeUnit.SECONDS));
            }

            assertThat(respostas).extracting(Resposta::status).containsExactlyInAnyOrder(200, 201);
            assertThat(respostas).extracting(r -> r.corpo().get("id").asText()).containsOnly(
                    respostas.get(0).corpo().get("id").asText());
            assertThat(contar("autorizacao")).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------- listagem ----------

    @Test
    void deveListarAsAutorizacoesDoBeneficiario() {
        autorizar(BENEFICIARIO, "CONV-001");
        autorizar(BENEFICIARIO, "CONV-002");
        autorizar("99999999999", "CONV-001");

        Resposta r = get("/api/v1/autorizacoes?beneficiarioId=" + BENEFICIARIO);
        Resposta vazia = get("/api/v1/autorizacoes?beneficiarioId=00000000000");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.corpo().findValuesAsText("convenioId")).containsExactlyInAnyOrder("CONV-001", "CONV-002");
        assertThat(vazia.status()).isEqualTo(200);
        assertThat(vazia.corpo()).isEmpty();
    }

    @Test
    void listarSemBeneficiarioDevolveValidacao() {
        Resposta r = get("/api/v1/autorizacoes");

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.corpo().get("code").asText()).isEqualTo("VALIDACAO");
        assertThat(r.corpo().get("errors").get(0).get("field").asText()).isEqualTo("beneficiarioId");
    }
}
