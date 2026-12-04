package br.com.portabilidade.adapter.in.web;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.application.port.out.OperacaoSolicitada;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * T4.4 — POST /operacoes (RF-03, RNF-02): só persiste SOLICITADA e notifica; o envio à Central é da Fase 5.
 * I-01, I-02, I-04 e as validações do contrato (05 §Operações).
 */
class OperacaoCriacaoApiTest extends OperacaoApiTestBase {

    @AfterEach
    void nuncaChamaOEnvioDaCentral() {
        wm.verify(0, postRequestedFor(urlPathMatching("/operacoes-portabilidade.*")));
    }

    @Test
    void deveCriarOperacaoSolicitadaComSnapshotDaAgendaSemEsperarACentral() {
        agendaPadrao();
        String chave = novaChave();

        Resposta r = criar(chave, "PAR-1", "PAR-2");

        assertThat(r.status()).isEqualTo(202);
        JsonNode op = r.corpo();
        String id = op.get("id").asText();
        assertThat(r.header("Location")).isEqualTo("/api/v1/operacoes/" + id);
        assertThat(r.header("Idempotent-Replayed")).isNull();
        assertThat(op.get("beneficiarioId").asText()).isEqualTo(BENEFICIARIO);
        assertThat(op.get("credorCessionario").asText()).isEqualTo("NOVA-CREDORA-SA");
        assertThat(op.get("status").asText()).isEqualTo("SOLICITADA");
        assertThat(op.get("statusExibicao").asText()).isEqualTo("PENDENTE");
        assertThat(op.get("terminal").asBoolean()).isFalse();
        assertThat(op.get("acoesDisponiveis")).isEmpty();
        assertThat(op.get("protocolo").isNull()).isTrue();
        assertThat(op.get("motivoRejeicao").isNull()).isTrue();
        assertThat(op.get("contaRecebimento").get("banco").asText()).isEqualTo("341");
        assertThat(op.get("contaRecebimento").get("agencia").asText()).isEqualTo("1234");
        assertThat(op.get("contaRecebimento").get("contaMascarada").asText()).isEqualTo("*****-0");
        assertThat(op.get("contaRecebimento").has("conta")).isFalse();
        assertThat(op.get("parcelas").findValuesAsText("parcelaId")).containsExactly("PAR-1", "PAR-2");
        assertThat(op.get("parcelas").get(0).get("valor").decimalValue()).isEqualByComparingTo("350.25");
        assertThat(op.get("parcelas").get(0).get("dataDesconto").asText()).isEqualTo(HOJE.plusMonths(1).toString());
        assertThat(op.get("valorTotal").decimalValue()).isEqualByComparingTo("700.50");
        assertThat(op.get("tentativasEnvio").asInt()).isZero();
        assertThat(op.get("tentativasConsulta").asInt()).isZero();
        assertThat(Instant.parse(op.get("criadaEm").asText())).isCloseTo(Instant.now(),
                org.assertj.core.api.Assertions.within(10, ChronoUnit.SECONDS));
        JsonNode evento = op.get("eventos").get(0);
        assertThat(op.get("eventos")).hasSize(1);
        assertThat(evento.get("id").isNumber()).isTrue();
        assertThat(evento.get("tipo").asText()).isEqualTo("OPERACAO_SOLICITADA");
        assertThat(evento.get("statusAnterior").isNull()).isTrue();
        assertThat(evento.get("statusNovo").asText()).isEqualTo("SOLICITADA");
        assertThat(evento.get("origem").asText()).isEqualTo("USUARIO");
        assertThat(evento.get("detalhe").get("contaMascarada").asText()).isEqualTo("*****-0");

        assertThat(contar("operacao")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from operacao_parcela where ativa", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("select idempotency_key from operacao", String.class)).isEqualTo(chave);
        assertThat(notificacoes.eventos()).containsExactly(new OperacaoSolicitada(UUID.fromString(id)));
    }

    @Test
    void credorCessionarioVemDaConfiguracaoMesmoQueOClienteMandeOutro() {
        agendaPadrao();
        Map<String, Object> corpo = new HashMap<>(corpo(CONTA, "PAR-1"));
        corpo.put("credorCessionario", "CREDOR-DO-CLIENTE");

        Resposta r = criar(novaChave(), corpo);

        assertThat(r.status()).isEqualTo(202);
        assertThat(r.corpo().get("credorCessionario").asText()).isEqualTo("NOVA-CREDORA-SA");
    }

    // ---------- idempotência ----------

    /** I-01. */
    @Test
    void mesmaChaveEMesmoPayloadDevolveAMesmaOperacaoComReplay() {
        agendaPadrao();
        String chave = novaChave();
        Resposta primeira = criar(chave, "PAR-1", "PAR-2");

        Resposta segunda = criar(chave, "PAR-2", "PAR-1");

        assertThat(segunda.status()).isEqualTo(200);
        assertThat(segunda.header("Idempotent-Replayed")).isEqualTo("true");
        assertThat(segunda.corpo().get("id").asText()).isEqualTo(primeira.corpo().get("id").asText());
        assertThat(segunda.header("Location")).isEqualTo(primeira.header("Location"));
        assertThat(contar("operacao")).isEqualTo(1);
        assertThat(contarEventos("REQUISICAO_DUPLICADA_IGNORADA")).isEqualTo(1);
        assertThat(segunda.corpo().get("eventos").findValuesAsText("tipo"))
                .containsExactly("OPERACAO_SOLICITADA", "REQUISICAO_DUPLICADA_IGNORADA");
        assertThat(segunda.corpo().get("eventos").get(1).get("detalhe").get("idempotencyKey").asText())
                .isEqualTo(chave);
        assertThat(notificacoes.eventos()).hasSize(1);
    }

    /** I-02. */
    @Test
    void mesmaChaveComPayloadDiferenteDevolve422() {
        agendaPadrao();
        String chave = novaChave();
        criar(chave, "PAR-1");

        Resposta r = criar(chave, corpo(Map.of("banco", "237", "agencia", "1234", "conta", "56789-0"), "PAR-1"));

        assertThat(r.status()).isEqualTo(422);
        assertThat(r.corpo().get("code").asText()).isEqualTo("IDEMPOTENCY_KEY_REUTILIZADA");
        assertThat(contar("operacao")).isEqualTo(1);
        assertThat(contarEventos("REQUISICAO_DUPLICADA_IGNORADA")).isZero();
    }

    /** I-04 (pré-checagem; a variante pela constraint está em OperacaoCorridaApiTest). */
    @Test
    void chavesDiferentesComAMesmaParcelaDevolve409() {
        agendaPadrao();
        criar(novaChave(), "PAR-1", "PAR-2");

        Resposta r = criar(novaChave(), "PAR-2");

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.corpo().get("code").asText()).isEqualTo("PARCELA_EM_OUTRA_OPERACAO");
        assertThat(r.corpo().get("parcelas").get(0).asText()).isEqualTo("PAR-2");
        assertThat(contar("operacao")).isEqualTo(1);
    }

    // ---------- Central ----------

    @Test
    void centralForaDoArNaCriacaoDevolve503ENaoCriaNada() {
        autorizar(BENEFICIARIO, "CONV-001");
        stub.agendaFalha(BENEFICIARIO, 503, "{\"codigo\":\"CENTRAL_INDISPONIVEL\",\"mensagem\":\"fora\"}");

        Resposta r = criar(novaChave(), "PAR-1");

        assertThat(r.status()).isEqualTo(503);
        assertThat(r.corpo().get("code").asText()).isEqualTo("CENTRAL_INDISPONIVEL");
        assertThat(contar("operacao")).isZero();
        assertThat(contar("operacao_evento")).isZero();
        assertThat(notificacoes.eventos()).isEmpty();
    }

    @Test
    void replayFuncionaComACentralForaDoAr() {
        agendaPadrao();
        String chave = novaChave();
        Resposta primeira = criar(chave, "PAR-1");
        stub.agendaFalha(BENEFICIARIO, 503, "{\"codigo\":\"CENTRAL_INDISPONIVEL\",\"mensagem\":\"fora\"}");

        Resposta replay = criar(chave, "PAR-1");

        assertThat(replay.status()).isEqualTo(200);
        assertThat(replay.corpo().get("id")).isEqualTo(primeira.corpo().get("id"));
        wm.verify(1, getRequestedFor(urlEqualTo("/beneficiarios/" + BENEFICIARIO + "/agenda")));
    }

    // ---------- validações ----------

    @Test
    void semIdempotencyKeyOuComChaveQueNaoEUuidDevolve400() {
        for (String chave : new String[] {null, "", "nao-e-uuid"}) {
            Resposta r = criar(chave, "PAR-1");

            assertThat(r.status()).as("chave %s", chave).isEqualTo(400);
            assertThat(r.corpo().get("code").asText()).isEqualTo("IDEMPOTENCY_KEY_OBRIGATORIA");
        }
        Resposta comCorpoInvalido = criar(null, corpo(Map.of("banco", "1", "agencia", "1", "conta", "x"), "PAR-1"));
        assertThat(comCorpoInvalido.corpo().get("code").asText()).as("D33: header antes do corpo")
                .isEqualTo("IDEMPOTENCY_KEY_OBRIGATORIA");
        wm.verify(0, getRequestedFor(anyUrl()));
    }

    @Test
    void listaDeParcelasVaziaOuDuplicadaDevolve422() {
        agendaPadrao();

        assertThat(criar(novaChave()).corpo().get("code").asText()).isEqualTo("PARCELAS_VAZIAS");
        Map<String, Object> semLista = new HashMap<>(corpo(CONTA));
        semLista.remove("parcelas");
        assertThat(criar(novaChave(), semLista).corpo().get("code").asText()).isEqualTo("PARCELAS_VAZIAS");
        Resposta dup = criar(novaChave(), "PAR-1", "PAR-1");
        assertThat(dup.status()).isEqualTo(422);
        assertThat(dup.corpo().get("code").asText()).isEqualTo("PARCELA_DUPLICADA");
        assertThat(contar("operacao")).isZero();
    }

    @Test
    void parcelaInelegivelOuForaDaAgendaDevolve422ComOMotivo() {
        agendaPadrao();

        for (List<String> caso : List.of(List.of("PAR-3", "STATUS_NAO_ABERTA"), List.of("PAR-HOJE", "DATA_PASSADA"),
                List.of("PAR-INEXISTENTE", "NAO_ENCONTRADA_NA_AGENDA"))) {
            Resposta r = criar(novaChave(), "PAR-1", caso.get(0));

            assertThat(r.status()).isEqualTo(422);
            assertThat(r.corpo().get("code").asText()).isEqualTo("PARCELA_INELEGIVEL");
            assertThat(r.corpo().get("parcelaId").asText()).isEqualTo(caso.get(0));
            assertThat(r.corpo().get("motivo").asText()).isEqualTo(caso.get(1));
        }
        assertThat(contar("operacao")).isZero();
    }

    @Test
    void semAutorizacaoDevolve403SemChamarACentral() {
        Resposta r = criar(novaChave(), "PAR-1");

        assertThat(r.status()).isEqualTo(403);
        assertThat(r.corpo().get("code").asText()).isEqualTo("AUTORIZACAO_AUSENTE");
        wm.verify(0, getRequestedFor(anyUrl()));
    }

    @Test
    void contaForaDoFormatoDevolveValidacaoNoCampo() {
        Resposta r = criar(novaChave(), corpo(Map.of("banco", "34", "agencia", "1234", "conta", "56789-0"), "PAR-1"));

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.corpo().get("code").asText()).isEqualTo("VALIDACAO");
        assertThat(r.corpo().get("errors").findValuesAsText("field")).containsExactly("contaRecebimento.banco");
        assertThat(r.bruto()).doesNotContain("\"34\"");
    }

    @Test
    void corpoSemContaOuSemBeneficiarioDevolveValidacao() {
        Map<String, Object> corpo = new HashMap<>(corpo(CONTA, "PAR-1"));
        corpo.remove("contaRecebimento");
        corpo.put("beneficiarioId", " ");

        Resposta r = criar(novaChave(), corpo);

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.corpo().get("errors").findValuesAsText("field"))
                .containsExactlyInAnyOrder("beneficiarioId", "contaRecebimento");
    }
}
