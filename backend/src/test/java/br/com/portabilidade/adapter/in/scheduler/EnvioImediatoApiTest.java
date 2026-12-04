package br.com.portabilidade.adapter.in.scheduler;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.portabilidade.adapter.in.web.OperacaoApiTestBase;
import br.com.portabilidade.adapter.out.central.CentralStub;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

/**
 * T5.1 — workers ligados (D45): o commit da criação dispara o envio imediato pelo listener after-commit (@Async).
 * Poll de 1 h, então só o listener pode ter enviado; o correlationId do POST chega à Central (TaskDecorator, D46).
 * O contexto é descartado no fim para o scheduler não seguir rodando nas outras classes.
 */
@TestPropertySource(properties = {"app.workers.enabled=true", "app.workers.poll-interval=1h"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class EnvioImediatoApiTest extends OperacaoApiTestBase {

    @Autowired
    private ScheduledTaskHolder agendador;

    @Test
    void commitDaCriacaoDisparaOEnvioImediatoUmaVez() {
        agendaPadrao();
        stub.envioAceita("PROT-IMEDIATO");

        Resposta r = post("/api/v1/operacoes", corpo(CONTA, "PAR-1"),
                Map.of("Idempotency-Key", novaChave(), "X-Correlation-Id", "corr-envio-imediato"));
        assertThat(r.status()).isEqualTo(202);
        String id = r.corpo().get("id").asText();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(get("/api/v1/operacoes/" + id).corpo().get("status").asText()).isEqualTo("PENDENTE"));
        wm.verify(exactly(1), postRequestedFor(urlEqualTo(CentralStub.ENVIO))
                .withHeader("Idempotency-Key", equalTo(id))
                .withHeader("X-Correlation-Id", equalTo("corr-envio-imediato")));
    }

    @Test
    void workersFicamAgendadosComOPollConfigurado() {
        assertThat(agendador.getScheduledTasks()).anySatisfy(t -> {
            assertThat(t.getTask()).isInstanceOf(FixedDelayTask.class);
            assertThat(((FixedDelayTask) t.getTask()).getIntervalDuration()).isEqualTo(Duration.ofHours(1));
            assertThat(t.getTask().toString()).contains("EnvioOperacaoWorker");
        });
    }
}
