package br.com.portabilidade.adapter.out.central;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.application.port.out.central.AutorizacaoCentral;
import br.com.portabilidade.application.port.out.central.ConvenioCentral;
import br.com.portabilidade.application.port.out.central.EnvioAceito;
import br.com.portabilidade.application.port.out.central.EnvioOperacao;
import br.com.portabilidade.application.port.out.central.ParcelaCentral;
import br.com.portabilidade.application.port.out.central.StatusCentral;
import br.com.portabilidade.config.AppProperties;
import br.com.portabilidade.config.RestClientConfig;
import br.com.portabilidade.domain.agenda.StatusParcela;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.slf4j.MDC;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/**
 * T3.4 — contrato do caminho feliz de cada endpoint contra o WireMock com respostas assinadas na hora.
 * Depois de cada teste, o stub confere que TODA requisição veio assinada, com X-Correlation-Id e, no envio,
 * Idempotency-Key.
 */
class CentralConveniosHttpClientContratoTest {

    static final ObjectMapper JSON = Jackson2ObjectMapperBuilder.json().build();

    @RegisterExtension
    static WireMockExtension wm = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().extensions(CentralStub.transformer()))
            .build();

    private final CentralStub stub = new CentralStub(wm);
    private CentralConveniosHttpClient client;

    static AppProperties.Central central(String baseUrl) {
        return new AppProperties.Central(URI.create(baseUrl), CentralStub.KEY_ID, CentralStub.SECRET,
                Duration.ofSeconds(2), Duration.ofSeconds(3), Duration.ofSeconds(300));
    }

    static CentralConveniosHttpClient client(String baseUrl) {
        return RestClientConfig.centralConveniosClient(central(baseUrl), Duration.ofSeconds(2), JSON,
                Clock.systemUTC());
    }

    static EnvioOperacao envio(UUID chave) {
        return new EnvioOperacao(chave, "12345678900", List.of("PAR-2", "PAR-1"), "NOVA-CREDORA-SA",
                new ContaRecebimento("341", "1234", "56789-0"));
    }

    @BeforeEach
    void criarClient() {
        client = client(wm.baseUrl());
    }

    @AfterEach
    void conferirRequisicoes() {
        MDC.clear();
        stub.verificarRequisicoesAssinadas();
    }

    @Test
    void deveListarConvenios() {
        stub.conveniosRetorna("[{\"convenioId\":\"CONV-001\",\"nome\":\"Governo do Estado — Servidores\"},"
                + "{\"convenioId\":\"CONV-002\",\"nome\":\"Prefeitura Municipal — Servidores\"}]");

        assertThat(client.listarConvenios()).containsExactly(
                new ConvenioCentral("CONV-001", "Governo do Estado — Servidores"),
                new ConvenioCentral("CONV-002", "Prefeitura Municipal — Servidores"));
    }

    @Test
    void deveRegistrarAutorizacaoEnviandoOCorpoDoContrato() {
        stub.autorizacaoRetorna("{\"autorizacaoId\":\"AUT-1\",\"beneficiarioId\":\"12345678900\","
                + "\"convenioId\":\"CONV-001\",\"criadaEm\":\"2026-12-03T12:00:00Z\"}");

        AutorizacaoCentral aut = client.registrarAutorizacao("12345678900", "CONV-001");

        assertThat(aut).isEqualTo(new AutorizacaoCentral("AUT-1", "12345678900", "CONV-001",
                Instant.parse("2026-12-03T12:00:00Z")));
        wm.verify(postRequestedFor(urlEqualTo("/autorizacoes"))
                .withHeader("Content-Type", equalTo("application/json"))
                .withRequestBody(equalToJson("{\"beneficiarioId\":\"12345678900\",\"convenioId\":\"CONV-001\"}")));
    }

    @Test
    void deveConsultarAgendaComValorEmEscalaDoisECredorOpcional() {
        stub.agendaRetorna("12345678900", "["
                + "{\"parcelaId\":\"PAR-1\",\"convenioId\":\"CONV-001\",\"valor\":350.25,"
                + "\"dataDesconto\":\"2027-01-05\",\"status\":\"ABERTA\",\"credorAtual\":\"BANCO-ALFA\"},"
                + "{\"parcelaId\":\"PAR-2\",\"convenioId\":\"CONV-001\",\"valor\":120,"
                + "\"dataDesconto\":\"2027-02-05\",\"status\":\"EM_PORTABILIDADE\"}]");

        List<ParcelaCentral> agenda = client.consultarAgenda("12345678900");

        assertThat(agenda).containsExactly(
                new ParcelaCentral("PAR-1", "CONV-001", new BigDecimal("350.25"), LocalDate.of(2027, 1, 5),
                        StatusParcela.ABERTA, "BANCO-ALFA"),
                new ParcelaCentral("PAR-2", "CONV-001", new BigDecimal("120.00"), LocalDate.of(2027, 2, 5),
                        StatusParcela.EM_PORTABILIDADE, null));
        wm.verify(getRequestedFor(urlEqualTo("/beneficiarios/12345678900/agenda")));
    }

    @Test
    void deveEnviarOperacaoComIdempotencyKeyECampoAssinaturaValido() throws Exception {
        UUID chave = UUID.randomUUID();
        stub.envioAceita("PROT-abc");

        EnvioAceito aceito = client.enviarOperacao(envio(chave));

        assertThat(aceito).isEqualTo(new EnvioAceito("PROT-abc", false));
        wm.verify(1, postRequestedFor(urlEqualTo(CentralStub.ENVIO))
                .withHeader("Idempotency-Key", equalTo(chave.toString()))
                .withHeader("Content-Type", equalTo("application/json"))
                .withRequestBody(equalToJson("{\"beneficiarioId\":\"12345678900\",\"parcelas\":[\"PAR-2\",\"PAR-1\"],"
                        + "\"credorCessionario\":\"NOVA-CREDORA-SA\",\"contaRecebimento\":{\"banco\":\"341\","
                        + "\"agencia\":\"1234\",\"conta\":\"56789-0\"},\"assinatura\":\"${json-unit.any-string}\"}")));

        JsonNode corpo = JSON.readTree(wm.getAllServeEvents().get(0).getRequest().getBody());
        List<String> parcelas = new ArrayList<>();
        corpo.get("parcelas").forEach(p -> parcelas.add(p.asText()));
        String canonica = HmacSigner.stringCanonicaOperacao(corpo.get("beneficiarioId").asText(), parcelas,
                corpo.get("credorCessionario").asText(), corpo.at("/contaRecebimento/banco").asText(),
                corpo.at("/contaRecebimento/agencia").asText(), corpo.at("/contaRecebimento/conta").asText());
        assertThat(CentralStub.SIGNER.verificarOperacao(canonica, corpo.get("assinatura").asText()))
                .as("campo assinatura (D24)").isTrue();
    }

    @Test
    void deveSinalizarReplayQuandoACentralDevolveIdempotentReplayed() {
        stub.envioAceitaComoReplay("PROT-abc");

        assertThat(client.enviarOperacao(envio(UUID.randomUUID()))).isEqualTo(new EnvioAceito("PROT-abc", true));
    }

    @Test
    void deveConsultarStatusPendenteComRetryAfter() {
        stub.statusPendente("PROT-1", "3");

        assertThat(client.consultarStatus("PROT-1")).isEqualTo(new StatusCentral.Pendente(Duration.ofSeconds(3)));
    }

    @Test
    void deveConsultarStatusConfirmada() {
        stub.statusConfirmada("PROT-1");

        assertThat(client.consultarStatus("PROT-1")).isEqualTo(new StatusCentral.Confirmada());
    }

    @Test
    void deveConsultarStatusRejeitadaComMotivo() {
        stub.statusRejeitada("PROT-1", "MARGEM_INSUFICIENTE");

        assertThat(client.consultarStatus("PROT-1")).isEqualTo(new StatusCentral.Rejeitada("MARGEM_INSUFICIENTE"));
    }

    @Test
    void devePropagarOCorrelationIdDoMdcEmTodasAsChamadas() {
        MDC.put("correlationId", "corr-fase3");
        stub.conveniosRetorna("[]");
        stub.statusConfirmada("PROT-1");

        client.listarConvenios();
        client.consultarStatus("PROT-1");

        wm.verify(2, anyRequestedFor(anyUrl()).withHeader("X-Correlation-Id", equalTo("corr-fase3")));
    }
}
