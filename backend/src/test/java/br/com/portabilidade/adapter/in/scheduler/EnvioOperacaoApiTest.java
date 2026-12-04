package br.com.portabilidade.adapter.in.scheduler;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

import br.com.portabilidade.adapter.out.central.CentralStub;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** T5.1 — worker de envio contra a Central simulada: I-05, I-11, I-12, I-13, Retry-After, isolamento e lock. */
class EnvioOperacaoApiTest extends AssincronoTestBase {

    private static final String ENVIO = CentralStub.ENVIO;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void i05TimeoutDepoisAceiteComAMesmaIdempotencyKeyEmTodasAsChamadas() {
        UUID id = criarOperacao();
        stub.envioTimeoutDepoisAceita("PROT-TIMEOUT");

        envio();
        assertThat(status(id)).isEqualTo("SOLICITADA");
        envio();

        JsonNode op = detalhe(id);
        assertThat(op.get("status").asText()).isEqualTo("PENDENTE");
        assertThat(op.get("protocolo").asText()).isEqualTo("PROT-TIMEOUT");
        assertThat(tiposDeEvento(id)).containsExactly("OPERACAO_SOLICITADA", "ENVIO_TENTATIVA_FALHOU", "ENVIO_ACEITO");
        JsonNode falha = op.get("eventos").get(1).get("detalhe");
        assertThat(falha.get("erro").get("tipo").asText()).isEqualTo("CENTRAL_TIMEOUT");
        assertThat(op.get("eventos").get(2).get("detalhe").get("replay").asBoolean()).isTrue();
        wm.verify(exactly(2), postRequestedFor(urlEqualTo(ENVIO)));
        wm.verify(exactly(2), postRequestedFor(urlEqualTo(ENVIO)).withHeader("Idempotency-Key", equalTo(id.toString())));
        assertTrilhaConsistente(id);
    }

    @Test
    void i11IndisponivelAteEsgotarAsTentativasVaiParaFalhaEnvio() {
        UUID id = criarOperacao();
        stub.envioFalha(503);

        for (int i = 0; i < 6; i++) {
            envio();
        }
        envio(); // já em FALHA_ENVIO: não envia de novo

        JsonNode op = detalhe(id);
        assertThat(op.get("status").asText()).isEqualTo("FALHA_ENVIO");
        assertThat(op.get("tentativasEnvio").asInt()).isEqualTo(6);
        assertThat(op.get("acoesDisponiveis").get(0).asText()).isEqualTo("REENVIAR");
        assertThat(contarEventos(id, "ENVIO_TENTATIVA_FALHOU")).isEqualTo(5);
        assertThat(contarEventos(id, "ENVIO_FALHOU_DEFINITIVO")).isEqualTo(1);
        assertThat(tiposDeEvento(id)).hasSize(7);
        wm.verify(exactly(6), postRequestedFor(urlEqualTo(ENVIO)).withHeader("Idempotency-Key", equalTo(id.toString())));
        assertTrilhaConsistente(id);
    }

    @Test
    void i12Erro400FalhaNaHoraComUmaTentativa() {
        UUID id = criarOperacao();
        stub.envioFalha(400, CentralStub.erro("REQUISICAO_INVALIDA"));

        envio();
        envio();

        JsonNode op = detalhe(id);
        assertThat(op.get("status").asText()).isEqualTo("FALHA_ENVIO");
        assertThat(op.get("eventos").get(1).get("tipo").asText()).isEqualTo("ENVIO_FALHOU_DEFINITIVO");
        assertThat(op.get("eventos").get(1).get("detalhe").get("motivo").asText()).isEqualTo("NAO_RETENTAVEL");
        wm.verify(exactly(1), postRequestedFor(urlEqualTo(ENVIO)));
        assertTrilhaConsistente(id);
    }

    @Test
    void i13Rejeicao422VaiParaRejeitadaELiberaAsParcelas() {
        UUID id = criarOperacao();
        stub.envioFalha(422, CentralStub.erro("PARCELA_INDISPONIVEL"));

        envio();

        JsonNode op = detalhe(id);
        assertThat(op.get("status").asText()).isEqualTo("REJEITADA");
        assertThat(op.get("motivoRejeicao").asText()).isEqualTo("PARCELA_INDISPONIVEL");
        assertThat(op.get("eventos").get(1).get("detalhe").get("fase").asText()).isEqualTo("ENVIO");
        assertThat(jdbc.queryForList("select ativa from operacao_parcela where operacao_id = ?", Boolean.class, id))
                .containsOnly(false);
        assertTrilhaConsistente(id);

        Resposta nova = criar(novaChave(), "PAR-1", "PAR-2");
        assertThat(nova.status()).as("as mesmas parcelas voltam a ser aceitas").isEqualTo(202);
    }

    @Test
    void retryAfterDaCentralAdiaAProximaTentativa() {
        UUID id = criarOperacao();
        stub.envioFalhaComRetryAfter(429, "30");

        envio();

        Instant agora = clock.instant();
        Instant proxima = Instant.parse(detalhe(id).get("proximaTentativaEm").asText());
        assertThat(proxima).isAfterOrEqualTo(agora.plusSeconds(30));
        assertThat(envio()).as("ainda não venceu").isZero();
        wm.verify(exactly(1), postRequestedFor(urlEqualTo(ENVIO)));
    }

    @Test
    void excecaoInesperadaNumaOperacaoNaoDerrubaOLote() {
        agendaPadrao();
        UUID a = UUID.fromString(criar(novaChave(), "PAR-1").corpo().get("id").asText());
        UUID b = UUID.fromString(criar(novaChave(), "PAR-2").corpo().get("id").asText());
        stub.envioAceitaPara(a, "PROT-A");
        stub.envioAceitaPara(b, "PROT-B");
        doThrow(new IllegalStateException("explodiu")).when(eventosSpy).anexar(eq(a), anyList());

        int processadas = envio();

        assertThat(processadas).isEqualTo(1);
        assertThat(status(a)).isEqualTo("SOLICITADA");
        assertThat(tiposDeEvento(a)).containsExactly("OPERACAO_SOLICITADA");
        assertThat(status(b)).isEqualTo("PENDENTE");
        assertTrilhaConsistente(a);
        assertTrilhaConsistente(b);

        org.mockito.Mockito.reset(eventosSpy);
        envio();

        assertThat(status(a)).as("volta no ciclo seguinte").isEqualTo("PENDENTE");
        assertThat(detalhe(a).get("protocolo").asText()).isEqualTo("PROT-A");
    }

    @Test
    void linhaTravadaPorOutroProcessoEPuladaEDepoisDeEnviadaNaoEReenviada() throws Exception {
        UUID id = criarOperacao();
        stub.envioAceita("PROT-1");
        CountDownLatch travou = new CountDownLatch(1);
        CountDownLatch soltar = new CountDownLatch(1);
        ExecutorService outro = Executors.newSingleThreadExecutor();
        try {
            Future<?> dono = outro.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
                jdbc.queryForObject("select id from operacao where id = ? for update", UUID.class, id);
                travou.countDown();
                aguardar(soltar);
            }));
            assertThat(travou.await(10, TimeUnit.SECONDS)).isTrue();

            clock.avancar(PASSO);
            assertThat(envioWorker.processarOperacao(id)).as("linha travada: pula, sem esperar").isFalse();
            assertThat(envioWorker.processarLote()).isZero();
            wm.verify(exactly(0), postRequestedFor(urlEqualTo(ENVIO)));

            soltar.countDown();
            dono.get(10, TimeUnit.SECONDS);
        } finally {
            soltar.countDown();
            outro.shutdownNow();
        }

        assertThat(envioWorker.processarOperacao(id)).isTrue();
        assertThat(envioWorker.processarOperacao(id)).as("já não está SOLICITADA").isFalse();
        assertThat(envioWorker.processarLote()).isZero();
        wm.verify(exactly(1), postRequestedFor(urlEqualTo(ENVIO)));
        assertThat(status(id)).isEqualTo("PENDENTE");
    }

    private static void aguardar(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("o teste não soltou o lock");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
