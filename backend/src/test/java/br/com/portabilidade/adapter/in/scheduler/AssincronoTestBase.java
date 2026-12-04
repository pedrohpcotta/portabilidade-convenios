package br.com.portabilidade.adapter.in.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.adapter.in.web.OperacaoApiTestBase;
import br.com.portabilidade.adapter.out.central.CentralStub;
import br.com.portabilidade.application.port.out.CarteiraRepositoryPort;
import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.support.MutableClock;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Base dos testes assíncronos (Fase 5): o backend roda com um {@link MutableClock} e os workers desligados; o teste
 * chama {@code processarLote()} e avança o relógio, sem espera real. O stub da Central acompanha o relógio (D51).
 * Spies nos ports de evento e carteira simulam falhas inesperadas (D44) e a carteira fora do ar.
 */
@Import(AssincronoTestBase.RelogioDeTeste.class)
public abstract class AssincronoTestBase extends OperacaoApiTestBase {

    /** Passo padrão do relógio: maior que o max-delay do perfil test (200 ms) e que um Retry-After de 1 s. */
    protected static final Duration PASSO = Duration.ofSeconds(5);

    @TestConfiguration(proxyBeanMethods = false)
    static class RelogioDeTeste {

        @Bean
        @Primary
        MutableClock relogioDeTeste() {
            return new MutableClock(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneId.of("America/Sao_Paulo"));
        }
    }

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected EnvioOperacaoWorker envioWorker;

    @MockitoSpyBean
    protected EventoRepositoryPort eventosSpy;

    @MockitoSpyBean
    protected CarteiraRepositoryPort carteiraSpy;

    @BeforeEach
    void sincronizarRelogios() {
        clock.definir(Instant.now().truncatedTo(ChronoUnit.MICROS));
        CentralStub.RELOGIO.usar(clock);
    }

    // ---------- cenário ----------

    /** Opt-in + agenda padrão + POST com PAR-1 e PAR-2 → id da operação SOLICITADA. */
    protected UUID criarOperacao() {
        agendaPadrao();
        Resposta r = criar(novaChave(), "PAR-1", "PAR-2");
        assertThat(r.status()).as(r.bruto()).isEqualTo(202);
        return UUID.fromString(r.corpo().get("id").asText());
    }

    /** Avança o relógio um {@link #PASSO} e roda um lote do worker de envio. */
    protected int envio() {
        clock.avancar(PASSO);
        return envioWorker.processarLote();
    }

    protected JsonNode detalhe(UUID id) {
        Resposta r = get("/api/v1/operacoes/" + id);
        assertThat(r.status()).isEqualTo(200);
        return r.corpo();
    }

    protected String status(UUID id) {
        return detalhe(id).get("status").asText();
    }

    protected List<String> tiposDeEvento(UUID id) {
        List<String> tipos = new ArrayList<>();
        detalhe(id).get("eventos").forEach(e -> tipos.add(e.get("tipo").asText()));
        return tipos;
    }

    protected int contarEventos(UUID id, String tipo) {
        return jdbc.queryForObject("select count(*) from operacao_evento where operacao_id = ? and tipo = ?",
                Integer.class, id, tipo);
    }

    /**
     * I-23: a trilha explica o status persistido. O primeiro evento nasce de {@code null}; cada {@code statusAnterior}
     * é o {@code statusNovo} do evento anterior (nenhuma mudança de status sem evento); o último {@code statusNovo} é
     * o status gravado na operação.
     */
    protected void assertTrilhaConsistente(UUID id) {
        JsonNode op = detalhe(id);
        JsonNode eventos = op.get("eventos");
        assertThat(eventos.size()).as("trilha de %s", id).isPositive();
        assertThat(eventos.get(0).get("statusAnterior").isNull()).as("primeiro evento").isTrue();
        String corrente = eventos.get(0).get("statusNovo").asText();
        for (int i = 1; i < eventos.size(); i++) {
            JsonNode e = eventos.get(i);
            assertThat(e.get("statusAnterior").asText()).as("evento %d (%s) de %s", i, e.get("tipo").asText(), id)
                    .isEqualTo(corrente);
            corrente = e.get("statusNovo").asText();
        }
        assertThat(op.get("status").asText()).as("status persistido de %s", id).isEqualTo(corrente);
    }
}
