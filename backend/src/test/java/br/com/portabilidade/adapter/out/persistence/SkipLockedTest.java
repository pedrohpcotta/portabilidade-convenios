package br.com.portabilidade.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * T2.5 — FOR UPDATE SKIP LOCKED com duas transações reais e concorrentes: a que chega depois pula as linhas
 * travadas, sem esperar. Coordenação por CountDownLatch (sem sleep); timeouts só para não travar o build se a
 * implementação bloquear em vez de pular.
 */
class SkipLockedTest extends PersistenciaTestBase {

    private static final Instant AGORA = T0.plus(Duration.ofMinutes(1));
    private static final long TIMEOUT_S = 10;

    @Autowired
    private OperacaoRepositoryPort operacoes;

    private final ExecutorService executor = Executors.newFixedThreadPool(2);

    @AfterEach
    void encerrar() {
        executor.shutdownNow();
    }

    /** Salva uma operação no status e com a próxima tentativa pedidos. */
    private UUID salvarCom(StatusOperacao status, Instant proximaTentativa, String parcelaId) {
        DadosOperacao d = solicitar(parcelaId).operacao().dados();
        Operacao op = Operacao.reconstituir(new DadosOperacao(d.id(), d.idempotencyKey(), d.requestHash(),
                d.beneficiarioId(), d.parcelas(), d.credorCessionario(), d.contaRecebimento(),
                status == StatusOperacao.PENDENTE ? "PROT-" + parcelaId : null, status, null, 0, 0, proximaTentativa,
                null, d.criadaEm(), d.atualizadaEm(), 0));
        return tx.execute(s -> operacoes.salvar(op)).id();
    }

    private static List<UUID> ids(List<Operacao> ops) {
        return ops.stream().map(Operacao::id).toList();
    }

    /**
     * T1 trava o resultado de {@code travar} e segura a transação aberta; enquanto isso T2 (outra thread, outra
     * transação) executa {@code consultaConcorrente}. Devolve o que T1 e T2 enxergaram.
     */
    private <A, B> Resultado<A, B> comLockSegurado(Supplier<A> travar, Supplier<B> consultaConcorrente)
            throws Exception {
        CountDownLatch travou = new CountDownLatch(1);
        CountDownLatch liberar = new CountDownLatch(1);
        Future<A> t1 = executor.submit(() -> tx.execute(s -> {
            A visto = travar.get();
            travou.countDown();
            try {
                assertThat(liberar.await(TIMEOUT_S, TimeUnit.SECONDS)).as("T2 não terminou: bloqueou?").isTrue();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return visto;
        }));
        aguardarLockOuFalhaDeT1(travou, t1);
        Future<B> t2 = executor.submit(() -> tx.execute(s -> consultaConcorrente.get()));
        try {
            B vistoPorT2 = t2.get(TIMEOUT_S, TimeUnit.SECONDS);
            return new Resultado<>(vistoPorT2, t1);
        } finally {
            liberar.countDown();
        }
    }

    /** Espera T1 travar; se T1 morrer antes, propaga a falha dela na hora. */
    private static void aguardarLockOuFalhaDeT1(CountDownLatch travou, Future<?> t1) throws Exception {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_S);
        while (!travou.await(50, TimeUnit.MILLISECONDS)) {
            if (t1.isDone()) {
                t1.get();
            }
            assertThat(System.nanoTime()).as("T1 não travou a tempo").isLessThan(limite);
        }
    }

    private record Resultado<A, B>(B vistoPorT2, Future<A> t1) {
        A vistoPorT1() throws Exception {
            return t1.get(TIMEOUT_S, TimeUnit.SECONDS);
        }
    }

    @Test
    void segundaTransacaoPulaALinhaTravadaEPegaAOutra() throws Exception {
        UUID maisAntiga = salvarCom(StatusOperacao.SOLICITADA, T0, "PAR-1");
        UUID outra = salvarCom(StatusOperacao.SOLICITADA, T0.plusSeconds(1), "PAR-2");

        Resultado<List<UUID>, List<UUID>> r = comLockSegurado(
                () -> ids(operacoes.buscarVencidasParaProcessar(StatusOperacao.SOLICITADA, AGORA, 1)),
                () -> ids(operacoes.buscarVencidasParaProcessar(StatusOperacao.SOLICITADA, AGORA, 2)));

        assertThat(r.vistoPorT1()).containsExactly(maisAntiga);
        assertThat(r.vistoPorT2()).containsExactly(outra);
    }

    @Test
    void comAUnicaLinhaTravadaASegundaTransacaoRecebeVazio() throws Exception {
        salvarCom(StatusOperacao.SOLICITADA, T0, "PAR-1");

        Resultado<List<UUID>, List<UUID>> r = comLockSegurado(
                () -> ids(operacoes.buscarVencidasParaProcessar(StatusOperacao.SOLICITADA, AGORA, 5)),
                () -> ids(operacoes.buscarVencidasParaProcessar(StatusOperacao.SOLICITADA, AGORA, 5)));

        assertThat(r.vistoPorT1()).hasSize(1);
        assertThat(r.vistoPorT2()).isEmpty();
    }

    @Test
    void lockPorIdTambemEPuladoPeloLoteDosWorkers() throws Exception {
        UUID travada = salvarCom(StatusOperacao.SOLICITADA, T0, "PAR-1");
        UUID livre = salvarCom(StatusOperacao.SOLICITADA, T0.plusSeconds(1), "PAR-2");

        Resultado<UUID, List<UUID>> r = comLockSegurado(
                () -> operacoes.buscarPorIdParaAtualizar(travada).orElseThrow().id(),
                () -> ids(operacoes.buscarVencidasParaProcessar(StatusOperacao.SOLICITADA, AGORA, 5)));

        assertThat(r.vistoPorT1()).isEqualTo(travada);
        assertThat(r.vistoPorT2()).containsExactly(livre);
    }

    @Test
    void loteFiltraPorStatusEVencimentoEOrdenaPelaMaisAntiga() {
        UUID segunda = salvarCom(StatusOperacao.SOLICITADA, T0.plusSeconds(30), "PAR-1");
        UUID primeira = salvarCom(StatusOperacao.SOLICITADA, T0, "PAR-2");
        UUID noLimite = salvarCom(StatusOperacao.SOLICITADA, AGORA, "PAR-3");
        salvarCom(StatusOperacao.SOLICITADA, AGORA.plusMillis(1), "PAR-4");
        salvarCom(StatusOperacao.PENDENTE, T0, "PAR-5");

        List<UUID> lote = tx.execute(s -> ids(operacoes.buscarVencidasParaProcessar(StatusOperacao.SOLICITADA,
                AGORA, 10)));
        List<UUID> limitado = tx.execute(s -> ids(operacoes.buscarVencidasParaProcessar(StatusOperacao.SOLICITADA,
                AGORA, 2)));

        assertThat(lote).containsExactly(primeira, segunda, noLimite);
        assertThat(limitado).containsExactly(primeira, segunda);
    }

    private Optional<UUID> reivindicar(Optional<UUID> somenteId, Set<UUID> ignorar) {
        return operacoes.reivindicarProximaVencida(StatusOperacao.SOLICITADA, AGORA, somenteId, ignorar)
                .map(Operacao::id);
    }

    private Optional<UUID> reivindicarEmTx(Optional<UUID> somenteId, Set<UUID> ignorar) {
        Optional<UUID> r = tx.execute(s -> reivindicar(somenteId, ignorar));
        return r;
    }

    @Test
    void reivindicacaoPegaUmaSoPulaATravadaEAsIgnoradas() throws Exception {
        UUID primeira = salvarCom(StatusOperacao.SOLICITADA, T0, "PAR-1");
        UUID segunda = salvarCom(StatusOperacao.SOLICITADA, T0.plusSeconds(1), "PAR-2");
        UUID terceira = salvarCom(StatusOperacao.SOLICITADA, T0.plusSeconds(2), "PAR-3");
        salvarCom(StatusOperacao.SOLICITADA, AGORA.plusMillis(1), "PAR-4");
        salvarCom(StatusOperacao.PENDENTE, T0, "PAR-5");

        Resultado<Optional<UUID>, Optional<UUID>> r = comLockSegurado(
                () -> reivindicar(Optional.empty(), Set.of()),
                () -> reivindicar(Optional.empty(), Set.of(segunda)));

        assertThat(r.vistoPorT1()).contains(primeira);
        assertThat(r.vistoPorT2()).as("pula a travada e a ignorada").contains(terceira);
        assertThat(reivindicarEmTx(Optional.empty(), Set.of(primeira, segunda, terceira))).isEmpty();
    }

    @Test
    void reivindicacaoPorIdRespeitaLockStatusEVencimento() throws Exception {
        UUID alvo = salvarCom(StatusOperacao.SOLICITADA, T0, "PAR-1");
        UUID futura = salvarCom(StatusOperacao.SOLICITADA, AGORA.plusSeconds(1), "PAR-2");
        UUID pendente = salvarCom(StatusOperacao.PENDENTE, T0, "PAR-3");

        Resultado<Optional<UUID>, Optional<UUID>> r = comLockSegurado(
                () -> reivindicar(Optional.of(alvo), Set.of()),
                () -> reivindicar(Optional.of(alvo), Set.of()));

        assertThat(r.vistoPorT1()).contains(alvo);
        assertThat(r.vistoPorT2()).as("travada: vazio, sem esperar").isEmpty();
        assertThat(reivindicarEmTx(Optional.of(futura), Set.of())).isEmpty();
        assertThat(reivindicarEmTx(Optional.of(pendente), Set.of())).isEmpty();
        assertThat(reivindicarEmTx(Optional.of(alvo), Set.of(alvo))).isEmpty();
    }

    @Test
    void metodosDeLockExigemTransacao() {
        assertThatThrownBy(() -> operacoes.buscarVencidasParaProcessar(StatusOperacao.SOLICITADA, AGORA, 1))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> operacoes.buscarPorIdParaAtualizar(UUID.randomUUID()))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> reivindicar(Optional.empty(), Set.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
