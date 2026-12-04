package br.com.portabilidade.adapter.in.web;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import br.com.portabilidade.TestcontainersConfiguration;
import br.com.portabilidade.adapter.out.central.CentralStub;
import br.com.portabilidade.application.usecase.ListarConveniosUseCase;
import br.com.portabilidade.support.EventosCapturados;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

/**
 * Base dos testes de API: backend inteiro em porta aleatória, Postgres real (Testcontainers) e a Central simulada
 * pelo WireMock com respostas assinadas (CentralStub). HTTP de verdade, sem @Transactional no teste: commits,
 * constraints e concorrência são os reais. Banco truncado, cache de convênios zerado e WireMock resetado por teste.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, EventosCapturados.class})
public abstract class ApiTestBase {

    protected static final String BENEFICIARIO = "12345678900";
    protected static final String CONVENIOS = """
            [{"convenioId":"CONV-001","nome":"Governo do Estado — Servidores"},
             {"convenioId":"CONV-002","nome":"Prefeitura Municipal"}]""";

    /**
     * Um único WireMock por JVM: o contexto Spring é reaproveitado entre as classes de teste, então a URL da Central
     * não pode mudar de uma classe para outra (uma WireMockExtension estática reiniciaria em outra porta).
     */
    protected static final WireMockServer wm = iniciarWireMock();

    private static WireMockServer iniciarWireMock() {
        WireMockServer server = new WireMockServer(wireMockConfig().dynamicPort()
                .extensions(CentralStub.transformer()));
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        return server;
    }

    @DynamicPropertySource
    static void apontarParaOWireMock(DynamicPropertyRegistry registry) {
        registry.add("app.central.base-url", wm::baseUrl);
        registry.add("app.central.hmac-secret", () -> CentralStub.SECRET);
        registry.add("app.central.key-id", () -> CentralStub.KEY_ID);
    }

    @LocalServerPort
    private int porta;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected ObjectMapper json;

    @Autowired
    private ListarConveniosUseCase listarConvenios;

    @Autowired
    protected EventosCapturados notificacoes;

    protected final CentralStub stub = new CentralStub(wm);
    private RestClient http;

    @BeforeEach
    void prepararAmbiente() {
        wm.resetAll();
        CentralStub.RELOGIO.usar(java.time.Clock.systemUTC());
        jdbc.execute("truncate operacao_evento, operacao_parcela, carteira_recebivel, operacao, autorizacao cascade");
        listarConvenios.invalidarCache();
        notificacoes.limpar();
        http = RestClient.builder()
                .baseUrl("http://localhost:" + porta)
                .requestFactory(new JdkClientHttpRequestFactory())
                .build();
    }

    @AfterEach
    void conferirAssinaturaDasChamadasACentral() {
        stub.verificarRequisicoesAssinadas();
    }

    // ---------- HTTP ----------

    protected record Resposta(int status, HttpHeaders headers, String bruto, JsonNode corpo) {

        public String header(String nome) {
            return headers.getFirst(nome);
        }
    }

    protected Resposta get(String path) {
        return chamar(HttpMethod.GET, path, null, Map.of());
    }

    protected Resposta post(String path, Object corpo) {
        return chamar(HttpMethod.POST, path, corpo, Map.of());
    }

    protected Resposta post(String path, Object corpo, Map<String, String> headers) {
        return chamar(HttpMethod.POST, path, corpo, headers);
    }

    protected Resposta chamar(HttpMethod metodo, String path, Object corpo, Map<String, String> headers) {
        try {
            RestClient.RequestBodySpec req = http.method(metodo).uri(path)
                    .headers(h -> new LinkedHashMap<>(headers).forEach(h::set));
            if (corpo != null) {
                req.contentType(MediaType.APPLICATION_JSON)
                        .body(corpo instanceof String s ? s : json.writeValueAsString(corpo));
            }
            ResponseEntity<String> r = req.retrieve()
                    .onStatus(s -> true, (rq, rs) -> { })
                    .toEntity(String.class);
            String bruto = r.getBody() == null ? "" : r.getBody();
            MediaType tipo = r.getHeaders().getContentType();
            boolean ehJson = tipo != null && (tipo.isCompatibleWith(MediaType.APPLICATION_JSON)
                    || tipo.isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
            // corpo não-JSON (HTML do Swagger, texto da recusa de CORS) fica só em `bruto`
            JsonNode no = bruto.isBlank() || !ehJson ? json.nullNode() : json.readTree(bruto);
            return new Resposta(r.getStatusCode().value(), r.getHeaders(), bruto, no);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------- banco ----------

    protected int contar(String tabela) {
        return jdbc.queryForObject("select count(*) from " + tabela, Integer.class);
    }

    protected int contarEventos(String tipo) {
        return jdbc.queryForObject("select count(*) from operacao_evento where tipo = ?", Integer.class, tipo);
    }

    protected void autorizar(String beneficiarioId, String convenioId) {
        jdbc.update("""
                insert into autorizacao (id, beneficiario_id, convenio_id, autorizacao_central_id, termo_versao,
                                         aceito_em, canal, status)
                values (gen_random_uuid(), ?, ?, ?, 'v1', now(), 'WEB', 'ATIVA')""",
                beneficiarioId, convenioId, "AUT-" + convenioId);
    }
}
