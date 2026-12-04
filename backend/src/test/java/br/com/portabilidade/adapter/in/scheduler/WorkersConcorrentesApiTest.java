package br.com.portabilidade.adapter.in.scheduler;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.adapter.out.central.CentralStub;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * T5.4 / I-21 — dois workers concorrentes (duas chamadas paralelas do método de lote, como duas instâncias): cada
 * operação é enviada UMA vez e cada protocolo consultado UMA vez por ciclo. A Central demora 300 ms por chamada para
 * os lotes se sobreporem de verdade.
 */
class WorkersConcorrentesApiTest extends AssincronoTestBase {

    private static final int OPERACOES = 10;
    private static final int ATRASO_MS = 300;

    /** 10 operações SOLICITADA, uma parcela cada (agenda própria com PAR-01..PAR-10). */
    private List<UUID> criarDez() {
        autorizar(BENEFICIARIO, "CONV-001");
        List<String> parcelas = IntStream.rangeClosed(1, OPERACOES)
                .mapToObj(i -> parcela("PAR-%02d".formatted(i), "ABERTA", LocalDate.now().plusMonths(i), "100.00"))
                .toList();
        stub.agendaRetorna(BENEFICIARIO, "[" + String.join(",", parcelas) + "]");
        List<UUID> ids = new ArrayList<>();
        for (int i = 1; i <= OPERACOES; i++) {
            Resposta r = criar(novaChave(), "PAR-%02d".formatted(i));
            assertThat(r.status()).as(r.bruto()).isEqualTo(202);
            ids.add(UUID.fromString(r.corpo().get("id").asText()));
        }
        return ids;
    }

    /** Roda {@code lote} em duas threads liberadas juntas; devolve o total processado pelas duas. */
    private int emDuasThreads(IntSupplier lote) throws Exception {
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> tarefa = () -> {
                largada.await();
                return lote.getAsInt();
            };
            Future<Integer> a = pool.submit(tarefa);
            Future<Integer> b = pool.submit(tarefa);
            largada.countDown();
            return a.get(60, TimeUnit.SECONDS) + b.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void i21DoisLotesDeEnvioEmParaleloEnviamCadaOperacaoUmaVez() throws Exception {
        List<UUID> ids = criarDez();
        for (int i = 0; i < ids.size(); i++) {
            stub.envioAceitaParaComAtraso(ids.get(i), "PROT-" + i, ATRASO_MS);
        }
        clock.avancar(PASSO);

        int processadas = emDuasThreads(envioWorker::processarLote);

        assertThat(processadas).isEqualTo(OPERACOES);
        for (UUID id : ids) {
            wm.verify(exactly(1), postRequestedFor(urlEqualTo(CentralStub.ENVIO))
                    .withHeader("Idempotency-Key", equalTo(id.toString())));
            assertThat(status(id)).isEqualTo("PENDENTE");
            assertThat(contarEventos(id, "ENVIO_ACEITO")).isEqualTo(1);
            assertTrilhaConsistente(id);
        }
    }

    @Test
    void i21DoisLotesDeConsultaEmParaleloConsultamCadaProtocoloUmaVezPorCiclo() throws Exception {
        List<UUID> ids = criarDez();
        for (int i = 0; i < ids.size(); i++) {
            stub.envioAceitaPara(ids.get(i), "PROT-" + i);
            stub.statusPendenteComAtraso("PROT-" + i, "1", ATRASO_MS);
        }
        envio();
        clock.avancar(PASSO);

        int processadas = emDuasThreads(consultaWorker::processarLote);

        assertThat(processadas).isEqualTo(OPERACOES);
        for (int i = 0; i < ids.size(); i++) {
            wm.verify(exactly(1), getRequestedFor(urlEqualTo(CentralStub.ENVIO + "/PROT-" + i)));
            assertThat(detalhe(ids.get(i)).get("tentativasConsulta").asInt()).isEqualTo(1);
            assertTrilhaConsistente(ids.get(i));
        }
    }
}
