package br.com.portabilidade.adapter.in.scheduler;

import static br.com.portabilidade.adapter.out.central.CentralStub.confirmada;
import static br.com.portabilidade.adapter.out.central.CentralStub.pendente;
import static br.com.portabilidade.adapter.out.central.CentralStub.rejeitada;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;

import br.com.portabilidade.adapter.out.central.CentralStub;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** T5.2 — worker de consulta e conclusão: I-16, I-17, I-18, carteira fora do ar e assinatura inválida. */
class ConsultaStatusApiTest extends AssincronoTestBase {

    private static final String STATUS_PROT_1 = CentralStub.ENVIO + "/PROT-1";

    private JsonNode carteira() {
        return get("/api/v1/carteira?beneficiarioId=" + BENEFICIARIO).corpo();
    }

    @Test
    void i16FluxoFelizComDoisPendentesConcluiEIncluiNaCarteira() {
        UUID id = criarPendente("PROT-1");
        stub.statusEmSequencia("PROT-1", pendente("1"), pendente("1"), confirmada("PROT-1"));

        consulta();
        consulta();
        assertThat(status(id)).isEqualTo("PENDENTE");
        consulta();

        JsonNode op = detalhe(id);
        assertThat(op.get("status").asText()).isEqualTo("CONCLUIDA");
        assertThat(op.get("statusExibicao").asText()).isEqualTo("CONFIRMADA");
        assertThat(op.get("terminal").asBoolean()).isTrue();
        assertThat(op.get("tentativasConsulta").asInt()).isEqualTo(2);
        assertThat(tiposDeEvento(id)).containsExactly("OPERACAO_SOLICITADA", "ENVIO_ACEITO", "OPERACAO_CONFIRMADA",
                "CONTA_RECEBIMENTO_ATUALIZADA");
        JsonNode itens = carteira();
        assertThat(itens).hasSize(2);
        assertThat(itens.findValuesAsText("parcelaId")).containsExactlyInAnyOrder("PAR-1", "PAR-2");
        assertThat(itens.findValuesAsText("operacaoId")).containsOnly(id.toString());
        assertThat(itens.get(0).get("contaRecebimento").get("contaMascarada").asText()).isEqualTo("*****-0");
        wm.verify(exactly(3), getRequestedFor(urlEqualTo(STATUS_PROT_1)));
        assertThat(consulta()).as("CONCLUIDA sai da fila").isZero();
        assertTrilhaConsistente(id);
    }

    @Test
    void i17RejeitadaNaConsultaLiberaAsParcelasECarteiraFicaVazia() {
        UUID id = criarPendente("PROT-1");
        stub.statusEmSequencia("PROT-1", rejeitada("PROT-1", "MARGEM_CONSIGNAVEL_INSUFICIENTE"));

        consulta();

        JsonNode op = detalhe(id);
        assertThat(op.get("status").asText()).isEqualTo("REJEITADA");
        assertThat(op.get("motivoRejeicao").asText()).isEqualTo("MARGEM_CONSIGNAVEL_INSUFICIENTE");
        assertThat(op.get("eventos").get(2).get("detalhe").get("fase").asText()).isEqualTo("CONSULTA");
        assertThat(jdbc.queryForList("select ativa from operacao_parcela where operacao_id = ?", Boolean.class, id))
                .containsOnly(false);
        assertThat(carteira()).isEmpty();
        assertTrilhaConsistente(id);
    }

    @Test
    void i18RetryAfterDaCentralERespeitado() {
        UUID id = criarPendente("PROT-1");
        stub.statusEmSequencia("PROT-1", pendente("5"));

        consulta();

        Instant agora = clock.instant();
        Instant proxima = Instant.parse(detalhe(id).get("proximaTentativaEm").asText());
        assertThat(proxima).isAfterOrEqualTo(agora.plusSeconds(5));
        clock.avancar(java.time.Duration.ofSeconds(4));
        assertThat(consultaWorker.processarLote()).as("antes do Retry-After não consulta").isZero();
        wm.verify(exactly(1), getRequestedFor(urlEqualTo(STATUS_PROT_1)));
    }

    @Test
    void carteiraFalhandoNaoMudaOStatusEAProximaConsultaConclui() {
        UUID id = criarPendente("PROT-1");
        stub.statusEmSequencia("PROT-1", confirmada("PROT-1"));
        doThrow(new IllegalStateException("carteira fora")).when(carteiraSpy).incluir(anyList());

        consulta();

        assertThat(status(id)).isEqualTo("PENDENTE");
        assertThat(contarEventos(id, "OPERACAO_CONFIRMADA")).isZero();
        assertThat(carteira()).isEmpty();
        assertTrilhaConsistente(id);

        Mockito.reset(carteiraSpy);
        consulta();

        assertThat(status(id)).isEqualTo("CONCLUIDA");
        assertThat(carteira()).hasSize(2);
        assertTrilhaConsistente(id);
    }

    @Test
    void assinaturaInvalidaNaConsultaERetentavel() {
        UUID id = criarPendente("PROT-1");
        stub.statusEmSequencia("PROT-1", confirmada("PROT-1").assinaturaInvalida(), confirmada("PROT-1"));

        consulta();
        assertThat(tiposDeEvento(id)).containsExactly("OPERACAO_SOLICITADA", "ENVIO_ACEITO", "CONSULTA_FALHOU");
        consulta();

        assertThat(status(id)).isEqualTo("CONCLUIDA");
        assertThat(detalhe(id).get("eventos").get(2).get("detalhe").get("erro").get("tipo").asText())
                .isEqualTo("CENTRAL_RESPOSTA_INVALIDA");
        assertTrilhaConsistente(id);
    }
}
