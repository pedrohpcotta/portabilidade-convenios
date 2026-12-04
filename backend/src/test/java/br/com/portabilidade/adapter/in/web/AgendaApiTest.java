package br.com.portabilidade.adapter.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import br.com.portabilidade.domain.operacao.FaseRejeicao;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.ParcelaOperacao;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

/** T4.3 — RF-02: agenda + reservas locais (CA-02.1..02.4) e falhas da Central pela API (I-07..I-10, RF-06). */
class AgendaApiTest extends ApiTestBase {

    private static final String AGENDA = "/api/v1/beneficiarios/" + BENEFICIARIO + "/agenda";
    private static final LocalDate HOJE = LocalDate.now(ZoneId.of("America/Sao_Paulo"));

    @Autowired
    private OperacaoRepositoryPort operacoes;

    private static String parcela(String id, String status, LocalDate data) {
        return """
                {"parcelaId":"%s","convenioId":"CONV-001","valor":350.25,"dataDesconto":"%s","status":"%s",
                 "credorAtual":"BANCO-ALFA"}""".formatted(id, data, status);
    }

    private static String agenda(String... parcelas) {
        return "[" + String.join(",", parcelas) + "]";
    }

    private Operacao operacaoLocal(String... parcelaIds) {
        List<ParcelaOperacao> parcelas = java.util.Arrays.stream(parcelaIds)
                .map(id -> new ParcelaOperacao(id, "CONV-001", new BigDecimal("350.25"), HOJE.plusMonths(1)))
                .toList();
        Operacao op = Operacao.solicitar(UUID.randomUUID(), UUID.randomUUID().toString(), "a".repeat(64), BENEFICIARIO,
                parcelas, "NOVA-CREDORA-SA", new ContaRecebimento("341", "1234", "56789-0"),
                Instant.now().truncatedTo(ChronoUnit.MICROS)).operacao();
        return operacoes.salvar(op);
    }

    private Resposta consultar() {
        return chamar(HttpMethod.GET, AGENDA, null, Map.of("X-Correlation-Id", "corr-agenda-1"));
    }

    private void conferirErro(Resposta r, int status, String code) {
        assertThat(r.status()).isEqualTo(status);
        assertThat(r.corpo().get("code").asText()).isEqualTo(code);
        assertThat(r.corpo().get("instance").asText()).isEqualTo(AGENDA);
        assertThat(r.header("X-Correlation-Id")).isEqualTo("corr-agenda-1");
        assertThat(r.corpo().get("correlationId").asText()).isEqualTo("corr-agenda-1");
    }

    // ---------- CA-02.1 ----------

    @Test
    void semAutorizacaoLocalDevolve403SemChamarACentral() {
        Resposta r = consultar();

        conferirErro(r, 403, "AUTORIZACAO_AUSENTE");
        wm.verify(0, getRequestedFor(urlEqualTo("/beneficiarios/" + BENEFICIARIO + "/agenda")));
    }

    @Test
    void centralSemAutorizacaoTambemViraAutorizacaoAusente() {
        autorizar(BENEFICIARIO, "CONV-001");
        stub.agendaFalha(BENEFICIARIO, 403, CentralStubErros.AUTORIZACAO_NAO_ENCONTRADA);

        conferirErro(consultar(), 403, "AUTORIZACAO_AUSENTE");
    }

    // ---------- I-07..I-10 ----------

    /** I-07, com o correlationId propagado até a Central (RNF-08). */
    @Test
    void agendaComCentralEm503Devolve503CentralIndisponivel() {
        autorizar(BENEFICIARIO, "CONV-001");
        stub.agendaFalha(BENEFICIARIO, 503, CentralStubErros.INDISPONIVEL);

        conferirErro(consultar(), 503, "CENTRAL_INDISPONIVEL");
        wm.verify(getRequestedFor(urlEqualTo("/beneficiarios/" + BENEFICIARIO + "/agenda"))
                .withHeader("X-Correlation-Id", equalTo("corr-agenda-1")));
    }

    /** I-08. */
    @Test
    void agendaComDelayMaiorQueOReadTimeoutDevolve504() {
        autorizar(BENEFICIARIO, "CONV-001");
        stub.agendaLenta(BENEFICIARIO, agenda(parcela("PAR-1", "ABERTA", HOJE.plusMonths(1))));

        conferirErro(consultar(), 504, "CENTRAL_TIMEOUT");
    }

    /** I-09. */
    @Test
    void agendaComAssinaturaDeRespostaInvalidaDevolve502() {
        autorizar(BENEFICIARIO, "CONV-001");
        stub.agendaComAssinaturaInvalida(BENEFICIARIO, agenda(parcela("PAR-1", "ABERTA", HOJE.plusMonths(1))));

        conferirErro(consultar(), 502, "CENTRAL_RESPOSTA_INVALIDA");
    }

    /** I-10. */
    @Test
    void agendaComJsonMalformadoDevolve502() {
        autorizar(BENEFICIARIO, "CONV-001");
        stub.agendaRetorna(BENEFICIARIO, "[{\"parcelaId\": ");

        conferirErro(consultar(), 502, "CENTRAL_RESPOSTA_INVALIDA");
    }

    // ---------- CA-02.2..02.4 ----------

    @Test
    void elegibilidadeCombinaAgendaDaCentralEReservasLocaisComAPrioridadeD3() {
        autorizar(BENEFICIARIO, "CONV-001");
        stub.conveniosRetorna(CONVENIOS);
        stub.agendaRetorna(BENEFICIARIO, agenda(
                parcela("PAR-ELEGIVEL", "ABERTA", HOJE.plusMonths(3)),
                parcela("PAR-NOSSA", "EM_PORTABILIDADE", HOJE.plusMonths(1)),
                parcela("PAR-OUTRO-CREDOR", "EM_PORTABILIDADE", HOJE.plusMonths(2)),
                parcela("PAR-HOJE", "ABERTA", HOJE),
                parcela("PAR-LIQUIDADA", "LIQUIDADA", HOJE.minusMonths(1)),
                parcela("PAR-REJEITADA-ANTES", "ABERTA", HOJE.plusMonths(4)),
                parcela("PAR-NOSSA-VENCIDA", "ABERTA", HOJE.minusMonths(2))));
        operacaoLocal("PAR-NOSSA", "PAR-NOSSA-VENCIDA");
        Operacao rejeitada = operacaoLocal("PAR-REJEITADA-ANTES");
        rejeitada.rejeitar("PARCELA_INDISPONIVEL", FaseRejeicao.ENVIO, 422, Instant.now());
        operacoes.salvar(rejeitada);

        Resposta r = consultar();

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.corpo().get("beneficiarioId").asText()).isEqualTo(BENEFICIARIO);
        assertThat(Instant.parse(r.corpo().get("consultadaEm").asText())).isCloseTo(Instant.now(),
                org.assertj.core.api.Assertions.within(5, ChronoUnit.SECONDS));
        JsonNode parcelas = r.corpo().get("parcelas");
        assertThat(parcelas.findValuesAsText("parcelaId")).containsExactly(
                "PAR-NOSSA-VENCIDA", "PAR-LIQUIDADA", "PAR-HOJE", "PAR-NOSSA", "PAR-OUTRO-CREDOR", "PAR-ELEGIVEL",
                "PAR-REJEITADA-ANTES");
        assertThat(motivo(parcelas, "PAR-NOSSA-VENCIDA")).isEqualTo("EM_OPERACAO_LOCAL");
        assertThat(motivo(parcelas, "PAR-LIQUIDADA")).isEqualTo("STATUS_NAO_ABERTA");
        assertThat(motivo(parcelas, "PAR-HOJE")).isEqualTo("DATA_PASSADA");
        assertThat(motivo(parcelas, "PAR-NOSSA")).isEqualTo("EM_OPERACAO_LOCAL");
        assertThat(motivo(parcelas, "PAR-OUTRO-CREDOR")).isEqualTo("STATUS_NAO_ABERTA");
        assertThat(motivo(parcelas, "PAR-ELEGIVEL")).isNull();
        assertThat(motivo(parcelas, "PAR-REJEITADA-ANTES")).as("operação rejeitada libera a parcela").isNull();
        assertThat(parcelas.findValuesAsText("elegivel")).containsExactly(
                "false", "false", "false", "false", "false", "true", "true");

        JsonNode p = parcelas.get(5);
        assertThat(p.get("convenioId").asText()).isEqualTo("CONV-001");
        assertThat(p.get("convenioNome").asText()).isEqualTo("Governo do Estado — Servidores");
        assertThat(p.get("valor").decimalValue()).isEqualByComparingTo("350.25");
        assertThat(p.get("dataDesconto").asText()).isEqualTo(HOJE.plusMonths(3).toString());
        assertThat(p.get("status").asText()).isEqualTo("ABERTA");
        assertThat(p.get("credorAtual").asText()).isEqualTo("BANCO-ALFA");
        assertThat(p.has("motivoInelegibilidade")).as("campo presente, com null").isTrue();
    }

    private static String motivo(JsonNode parcelas, String parcelaId) {
        for (JsonNode p : parcelas) {
            if (p.get("parcelaId").asText().equals(parcelaId)) {
                return p.get("motivoInelegibilidade").isNull() ? null : p.get("motivoInelegibilidade").asText();
            }
        }
        throw new AssertionError("parcela ausente: " + parcelaId);
    }

    /** Corpos de erro da Central usados aqui. */
    private static final class CentralStubErros {
        static final String INDISPONIVEL = "{\"codigo\":\"CENTRAL_INDISPONIVEL\",\"mensagem\":\"fora\"}";
        static final String AUTORIZACAO_NAO_ENCONTRADA =
                "{\"codigo\":\"AUTORIZACAO_NAO_ENCONTRADA\",\"mensagem\":\"sem opt-in\"}";
    }
}
