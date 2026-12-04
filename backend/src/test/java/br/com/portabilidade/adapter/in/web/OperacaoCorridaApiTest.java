package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * T4.4 — idempotência sob corrida (I-03, I-04, ADR-0004). A corrida real (10 threads) pode ou não chegar à
 * constraint; as variantes determinísticas forçam o caminho da violação com um spy no port: a pré-checagem não vê
 * o registro do vencedor, o INSERT viola a constraint, o adapter a identifica pelo nome e o use case relê numa
 * transação nova.
 */
class OperacaoCorridaApiTest extends OperacaoApiTestBase {

    private static final int THREADS = 10;

    @MockitoSpyBean
    private OperacaoRepositoryPort operacoes;

    /** I-03. */
    @Test
    void dezRequisicoesConcorrentesComAMesmaChaveCriamUmaUnicaOperacao() throws Exception {
        agendaPadrao();
        String chave = novaChave();
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        List<Resposta> respostas = new ArrayList<>();
        try {
            List<Future<Resposta>> futuros = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futuros.add(pool.submit(() -> {
                    largada.await();
                    return criar(chave, "PAR-1", "PAR-2");
                }));
            }
            largada.countDown();
            for (Future<Resposta> f : futuros) {
                respostas.add(f.get(60, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(respostas).as("toda resposta é 200/202 (corpos: %s)", respostas.stream().map(Resposta::bruto).toList())
                .extracting(Resposta::status).containsOnly(200, 202);
        assertThat(contar("operacao")).isEqualTo(1);
        String id = jdbc.queryForObject("select id::text from operacao", String.class);
        assertThat(respostas).extracting(r -> r.corpo().get("id").asText()).containsOnly(id);
        assertThat(respostas).extracting(Resposta::status).containsOnly(200, 202);
        assertThat(respostas).filteredOn(r -> r.status() == 202).hasSize(1);
        long replays = respostas.stream().filter(r -> r.status() == 200).count();
        assertThat(replays).isEqualTo(THREADS - 1);
        assertThat(respostas).filteredOn(r -> r.status() == 200)
                .allSatisfy(r -> assertThat(r.header("Idempotent-Replayed")).isEqualTo("true"));
        assertThat(contarEventos("REQUISICAO_DUPLICADA_IGNORADA")).isEqualTo((int) replays);
        assertThat(contarEventos("OPERACAO_SOLICITADA")).isEqualTo(1);
        assertThat(notificacoes.eventos()).hasSize(1);
    }

    /** I-03 determinístico, mesmo payload: violação de uk_operacao_idempotency_key → 200 + evento na transação nova. */
    @Test
    void perdedorDaCorridaNaChaveViraReplayComEventoGravadoNaTransacaoNova() {
        agendaPadrao();
        String chave = novaChave();
        Resposta vencedor = criar(chave, "PAR-1");
        doReturn(Optional.empty()).doCallRealMethod().when(operacoes).buscarPorIdempotencyKey(chave);
        doReturn(Set.of()).doCallRealMethod().when(operacoes).parcelasReservadas(any());

        Resposta perdedor = criar(chave, "PAR-1");

        verify(operacoes, times(2)).salvar(any()); // vencedor + o INSERT do perdedor, que violou a constraint
        assertThat(perdedor.status()).isEqualTo(200);
        assertThat(perdedor.header("Idempotent-Replayed")).isEqualTo("true");
        assertThat(perdedor.corpo().get("id")).isEqualTo(vencedor.corpo().get("id"));
        assertThat(contar("operacao")).isEqualTo(1);
        assertThat(contarEventos("REQUISICAO_DUPLICADA_IGNORADA")).isEqualTo(1);
        assertThat(notificacoes.eventos()).hasSize(1);
    }

    /**
     * I-03 determinístico, com a janela que o CI pegou (Fase 6): o vencedor faz commit entre a checagem da chave e a
     * avaliação de elegibilidade do perdedor. As parcelas aparecem reservadas, mas pela própria operação desta chave:
     * o resultado tem que ser o replay (200), não 422 PARCELA_INELEGIVEL.
     */
    @Test
    void perdedorQueVeAsParcelasReservadasPeloVencedorDaMesmaChaveViraReplay() {
        agendaPadrao();
        String chave = novaChave();
        Resposta vencedor = criar(chave, "PAR-1", "PAR-2");
        doReturn(Optional.empty()).doCallRealMethod().when(operacoes).buscarPorIdempotencyKey(chave);

        Resposta perdedor = criar(chave, "PAR-1", "PAR-2");

        assertThat(perdedor.status()).as(perdedor.bruto()).isEqualTo(200);
        assertThat(perdedor.header("Idempotent-Replayed")).isEqualTo("true");
        assertThat(perdedor.corpo().get("id")).isEqualTo(vencedor.corpo().get("id"));
        assertThat(contar("operacao")).isEqualTo(1);
        assertThat(contarEventos("REQUISICAO_DUPLICADA_IGNORADA")).isEqualTo(1);
    }

    /** Mesma janela, outro payload com a mesma chave: continua 422 IDEMPOTENCY_KEY_REUTILIZADA (a chave manda). */
    @Test
    void perdedorQueVeAsParcelasReservadasComOutroPayloadRecebeChaveReutilizada() {
        agendaPadrao();
        String chave = novaChave();
        criar(chave, "PAR-1", "PAR-2");
        doReturn(Optional.empty()).doCallRealMethod().when(operacoes).buscarPorIdempotencyKey(chave);

        Resposta perdedor = criar(chave, "PAR-1");

        assertThat(perdedor.status()).as(perdedor.bruto()).isEqualTo(422);
        assertThat(perdedor.corpo().get("code").asText()).isEqualTo("IDEMPOTENCY_KEY_REUTILIZADA");
    }

    /** I-03 determinístico, outro payload: a releitura encontra hash diferente → 422. */
    @Test
    void perdedorDaCorridaNaChaveComOutroPayloadRecebe422() {
        agendaPadrao();
        String chave = novaChave();
        criar(chave, "PAR-1");
        doReturn(Optional.empty()).doCallRealMethod().when(operacoes).buscarPorIdempotencyKey(chave);
        doReturn(Set.of()).doCallRealMethod().when(operacoes).parcelasReservadas(any());

        Resposta perdedor = criar(chave, "PAR-2");

        verify(operacoes, times(2)).salvar(any());
        assertThat(perdedor.status()).isEqualTo(422);
        assertThat(perdedor.corpo().get("code").asText()).isEqualTo("IDEMPOTENCY_KEY_REUTILIZADA");
        assertThat(contar("operacao")).isEqualTo(1);
        assertThat(contarEventos("REQUISICAO_DUPLICADA_IGNORADA")).isZero();
    }

    /** I-04 pela constraint: uk_parcela_ativa → 409 PARCELA_EM_OUTRA_OPERACAO (dívida da Fase 2). */
    @Test
    void perdedorDaCorridaNaParcelaRecebe409() {
        agendaPadrao();
        criar(novaChave(), "PAR-1");
        doReturn(Set.of()).doCallRealMethod().when(operacoes).parcelasReservadas(any());

        Resposta perdedor = criar(novaChave(), "PAR-2", "PAR-1");

        verify(operacoes, times(2)).salvar(any());
        assertThat(perdedor.status()).isEqualTo(409);
        assertThat(perdedor.corpo().get("code").asText()).isEqualTo("PARCELA_EM_OUTRA_OPERACAO");
        assertThat(perdedor.corpo().get("parcelas").get(0).asText()).isEqualTo("PAR-1");
        assertThat(contar("operacao")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from operacao_parcela", Integer.class)).isEqualTo(1);
        assertThat(notificacoes.eventos()).hasSize(1);
    }
}
