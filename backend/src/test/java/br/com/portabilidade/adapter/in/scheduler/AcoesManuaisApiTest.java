package br.com.portabilidade.adapter.in.scheduler;

import static br.com.portabilidade.adapter.out.central.CentralStub.confirmada;
import static br.com.portabilidade.adapter.out.central.CentralStub.pendente;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.adapter.out.central.CentralStub;
import br.com.portabilidade.application.port.out.OperacaoSolicitada;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** T5.3 — expiração, reconsulta e reenvio manuais: I-06, I-19 e I-20 (CA-04.4, CA-04.5, D49, D50). */
class AcoesManuaisApiTest extends AssincronoTestBase {

    private Resposta acao(UUID id, String acao) {
        return post("/api/v1/operacoes/" + id + "/" + acao, Map.of(), Map.of("X-Correlation-Id", "corr-acao"));
    }

    private UUID criarEmFalhaEnvio() {
        UUID id = criarOperacao();
        stub.envioFalha(400, CentralStub.erro("REQUISICAO_INVALIDA"));
        envio();
        assertThat(status(id)).isEqualTo("FALHA_ENVIO");
        return id;
    }

    @Test
    void i19PrazoEstouradoExpiraEReconsultaVoltaAPendenteAteConcluir() {
        UUID id = criarPendente("PROT-1");
        stub.statusEmSequencia("PROT-1", pendente("1"));
        consulta();
        consulta();
        assertThat(status(id)).isEqualTo("PENDENTE");

        clock.avancar(Duration.ofMinutes(10));
        consulta();

        JsonNode expirada = detalhe(id);
        assertThat(expirada.get("status").asText()).isEqualTo("EXPIRADA");
        assertThat(expirada.get("statusExibicao").asText()).isEqualTo("FALHA");
        assertThat(expirada.get("terminal").asBoolean()).isTrue();
        assertThat(expirada.get("acoesDisponiveis").get(0).asText()).isEqualTo("RECONSULTAR");
        assertThat(tiposDeEvento(id)).last().isEqualTo("OPERACAO_EXPIRADA");
        assertThat(consulta()).as("EXPIRADA sai da fila").isZero();
        assertTrilhaConsistente(id);

        Resposta r = acao(id, "reconsulta");

        assertThat(r.status()).isEqualTo(202);
        assertThat(r.corpo().get("status").asText()).isEqualTo("PENDENTE");
        assertThat(r.corpo().get("terminal").asBoolean()).isFalse();
        assertThat(r.corpo().get("tentativasConsulta").asInt()).isZero();
        assertThat(r.corpo().get("acoesDisponiveis")).isEmpty();
        assertThat(tiposDeEvento(id)).last().isEqualTo("RECONSULTA_SOLICITADA");

        stub.statusEmSequencia("PROT-1", confirmada("PROT-1"));
        consulta();

        assertThat(status(id)).isEqualTo("CONCLUIDA");
        assertThat(tiposDeEvento(id)).containsExactly("OPERACAO_SOLICITADA", "ENVIO_ACEITO", "OPERACAO_EXPIRADA",
                "RECONSULTA_SOLICITADA", "OPERACAO_CONFIRMADA", "CONTA_RECEBIMENTO_ATUALIZADA");
        assertTrilhaConsistente(id);
    }

    @Test
    void i19TentativasEsgotadasTambemExpiram() {
        UUID id = criarPendente("PROT-1");
        stub.statusEmSequencia("PROT-1", pendente("1"));

        for (int i = 0; i < 30; i++) {
            consulta();
        }

        JsonNode op = detalhe(id);
        assertThat(op.get("status").asText()).isEqualTo("EXPIRADA");
        assertThat(op.get("tentativasConsulta").asInt()).isEqualTo(30);
        assertThat(op.get("eventos").get(2).get("detalhe").get("tentativas").asInt()).isEqualTo(30);
        assertTrilhaConsistente(id);
    }

    @Test
    void i06ReenvioManualUsaAMesmaIdempotencyKeyENotificaParaOEnvioImediato() {
        UUID id = criarEmFalhaEnvio();
        notificacoes.limpar();

        Resposta r = acao(id, "reenvio");

        assertThat(r.status()).isEqualTo(202);
        assertThat(r.corpo().get("status").asText()).isEqualTo("SOLICITADA");
        assertThat(r.corpo().get("tentativasEnvio").asInt()).isZero();
        assertThat(tiposDeEvento(id)).last().isEqualTo("REENVIO_SOLICITADO");
        assertThat(notificacoes.eventos()).as("D49: reenvio dispara o envio imediato")
                .containsExactly(new OperacaoSolicitada(id));

        stub.envioAceita("PROT-REENVIO");
        envio();

        assertThat(status(id)).isEqualTo("PENDENTE");
        wm.verify(exactly(2), postRequestedFor(urlEqualTo(CentralStub.ENVIO)));
        wm.verify(exactly(2), postRequestedFor(urlEqualTo(CentralStub.ENVIO))
                .withHeader("Idempotency-Key", equalTo(id.toString())));
        assertTrilhaConsistente(id);
    }

    private void assertAcaoNaoPermitida(Resposta r) {
        assertThat(r.status()).isEqualTo(409);
        assertThat(r.corpo().get("code").asText()).isEqualTo("ACAO_NAO_PERMITIDA");
        assertThat(r.corpo().get("correlationId").asText()).isEqualTo("corr-acao");
    }

    @Test
    void i20ReenvioOuReconsultaDePendenteDevolve409() {
        UUID id = criarPendente("PROT-1");

        assertAcaoNaoPermitida(acao(id, "reenvio"));
        assertAcaoNaoPermitida(acao(id, "reconsulta"));

        assertThat(status(id)).isEqualTo("PENDENTE");
        assertThat(tiposDeEvento(id)).containsExactly("OPERACAO_SOLICITADA", "ENVIO_ACEITO");
    }

    @Test
    void i20ReconsultaDeFalhaEnvioDevolve409() {
        UUID id = criarEmFalhaEnvio();

        assertAcaoNaoPermitida(acao(id, "reconsulta"));

        assertThat(status(id)).isEqualTo("FALHA_ENVIO");
        assertTrilhaConsistente(id);
    }

    @Test
    void i20ReenvioDeOperacaoConcluidaDevolve409() {
        UUID id = criarPendente("PROT-1");
        stub.statusEmSequencia("PROT-1", confirmada("PROT-1"));
        consulta();
        assertThat(status(id)).isEqualTo("CONCLUIDA");

        assertThat(acao(id, "reenvio").status()).isEqualTo(409);
        assertThat(acao(id, "reconsulta").status()).isEqualTo(409);
    }

    @Test
    void acaoEmOperacaoInexistenteDevolve404() {
        for (String acao : List.of("reenvio", "reconsulta")) {
            Resposta r = acao(UUID.randomUUID(), acao);

            assertThat(r.status()).as(acao).isEqualTo(404);
            assertThat(r.corpo().get("code").asText()).isEqualTo("OPERACAO_NAO_ENCONTRADA");
        }
    }

}
