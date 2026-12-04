package br.com.portabilidade.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.port.in.ProcessamentoOperacaoException;
import br.com.portabilidade.application.port.out.central.CentralErroClienteException;
import br.com.portabilidade.application.port.out.central.CentralIndisponivelException;
import br.com.portabilidade.application.port.out.central.StatusCentral;
import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.EventoOperacao;
import br.com.portabilidade.domain.operacao.LimitesConsulta;
import br.com.portabilidade.domain.operacao.LimitesEnvio;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.OperacaoCriada;
import br.com.portabilidade.domain.operacao.ParcelaOperacao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import br.com.portabilidade.domain.operacao.TipoEvento;
import br.com.portabilidade.domain.shared.BackoffPolicy;
import br.com.portabilidade.support.FakeCarteira;
import br.com.portabilidade.support.FakeCentral;
import br.com.portabilidade.support.FakeEventos;
import br.com.portabilidade.support.FakeOperacoes;
import br.com.portabilidade.support.MutableClock;
import br.com.portabilidade.support.RandomNoTeto;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

/** T5.2 — resposta da consulta → transição (06 §2), conclusão com a carteira na mesma unidade e D48, com fakes. */
class ConsultarStatusOperacaoUseCaseTest {

    private static final Instant T0 = Instant.parse("2026-12-03T15:00:00Z");
    private static final ContaRecebimento CONTA = new ContaRecebimento("341", "1234", "56789-0");
    private static final ConfiguracaoWorkers CONFIG = new ConfiguracaoWorkers(new LimitesEnvio(6),
            new BackoffPolicy(Duration.ofSeconds(1), Duration.ofSeconds(30)),
            new LimitesConsulta(3, Duration.ofMinutes(10)),
            new BackoffPolicy(Duration.ofSeconds(2), Duration.ofSeconds(30)));

    private final MutableClock clock = new MutableClock(T0, ZoneId.of("America/Sao_Paulo"));
    private final FakeOperacoes operacoes = new FakeOperacoes();
    private final FakeEventos eventos = new FakeEventos();
    private final FakeCentral central = new FakeCentral();
    private final FakeCarteira carteira = new FakeCarteira();
    private final ConsultarStatusOperacaoUseCase useCase = new ConsultarStatusOperacaoUseCase(operacoes, eventos,
            central, new ConcluirOperacaoUseCase(carteira), TransactionOperations.withoutTransaction(), clock,
            new RandomNoTeto(), CONFIG);

    /** Operação PENDENTE com protocolo PROT-1, consulta vencida em T0. */
    private Operacao pendente() {
        OperacaoCriada criada = Operacao.solicitar(UUID.randomUUID(), UUID.randomUUID().toString(), "a".repeat(64),
                "12345678900", List.of(
                        new ParcelaOperacao("PAR-1", "CONV-001", new BigDecimal("350.25"), LocalDate.parse("2027-01-05")),
                        new ParcelaOperacao("PAR-2", "CONV-002", new BigDecimal("100.00"), LocalDate.parse("2027-02-05"))),
                "NOVA-CREDORA-SA", CONTA, T0.minusSeconds(10));
        Operacao op = criada.operacao();
        op.aceitarProtocolo("PROT-1", false, T0, T0.minusSeconds(5), CONFIG.limitesConsulta());
        operacoes.salvar(op);
        return op;
    }

    private DadosOperacao dados(UUID id) {
        return operacoes.buscarPorId(id).orElseThrow().dados();
    }

    private List<TipoEvento> tipos(UUID id) {
        return eventos.listarPorOperacao(id).stream().map(EventoOperacao::tipo).toList();
    }

    private Optional<UUID> processar() {
        return useCase.processarProxima(Optional.empty(), Set.of());
    }

    @Test
    void pendenteSemEventoAgendaComOMaiorEntreRetryAfterEBackoff() {
        Operacao op = pendente();
        central.respostasStatus.add(new StatusCentral.Pendente(Duration.ofSeconds(1)));

        assertThat(processar()).contains(op.id());

        DadosOperacao d = dados(op.id());
        assertThat(d.status()).isEqualTo(StatusOperacao.PENDENTE);
        assertThat(d.tentativasConsulta()).isEqualTo(1);
        assertThat(d.proximaTentativaEm()).as("backoff(0) = 2 s > Retry-After 1 s").isEqualTo(T0.plusSeconds(2));
        assertThat(tipos(op.id())).isEmpty();
        assertThat(central.consultas).containsExactly("PROT-1");
    }

    @Test
    void retryAfterMaiorQueOBackoffPrevalece() {
        Operacao op = pendente();
        central.respostasStatus.add(new StatusCentral.Pendente(Duration.ofSeconds(5)));

        processar();

        assertThat(dados(op.id()).proximaTentativaEm()).isEqualTo(T0.plusSeconds(5));
    }

    @Test
    void confirmadaConcluiEIncluiNaCarteiraNaMesmaUnidade() {
        Operacao op = pendente();
        central.respostasStatus.add(new StatusCentral.Confirmada());

        processar();

        DadosOperacao d = dados(op.id());
        assertThat(d.status()).isEqualTo(StatusOperacao.CONCLUIDA);
        assertThat(tipos(op.id())).containsExactly(TipoEvento.OPERACAO_CONFIRMADA,
                TipoEvento.CONTA_RECEBIMENTO_ATUALIZADA);
        assertThat(carteira.itens).extracting(CarteiraRecebivel::parcelaId).containsExactly("PAR-1", "PAR-2");
        assertThat(carteira.itens).allSatisfy(c -> {
            assertThat(c.operacaoId()).isEqualTo(op.id());
            assertThat(c.beneficiarioId()).isEqualTo("12345678900");
            assertThat(c.conta()).isEqualTo(CONTA);
            assertThat(c.incluidaEm()).isEqualTo(T0);
        });
        assertThat(carteira.itens.get(1).convenioId()).isEqualTo("CONV-002");
        assertThat(carteira.itens.get(1).valor()).isEqualByComparingTo("100.00");
    }

    @Test
    void carteiraFalhandoNadaMudaDeStatus() {
        Operacao op = pendente();
        central.respostasStatus.add(new StatusCentral.Confirmada());
        carteira.falha = new IllegalStateException("carteira fora");

        assertThatThrownBy(this::processar).isInstanceOfSatisfying(ProcessamentoOperacaoException.class,
                e -> assertThat(e.operacaoId()).isEqualTo(op.id()));

        assertThat(dados(op.id()).status()).isEqualTo(StatusOperacao.PENDENTE);
        assertThat(tipos(op.id())).isEmpty();
    }

    @Test
    void rejeitadaVaiParaRejeitadaNaFaseConsulta() {
        Operacao op = pendente();
        central.respostasStatus.add(new StatusCentral.Rejeitada("MARGEM_CONSIGNAVEL_INSUFICIENTE"));

        processar();

        assertThat(dados(op.id()).status()).isEqualTo(StatusOperacao.REJEITADA);
        assertThat(dados(op.id()).motivoRejeicao()).isEqualTo("MARGEM_CONSIGNAVEL_INSUFICIENTE");
        assertThat(eventos.listarPorOperacao(op.id()).get(0).detalhe())
                .containsEntry("fase", "CONSULTA").containsEntry("httpStatus", 200);
        assertThat(carteira.itens).isEmpty();
    }

    @Test
    void erroRetentavelOuNaoViraFalhaDeConsultaComBackoff() {
        Operacao a = pendente();
        Operacao b = pendente();
        central.respostasStatus.add(new CentralIndisponivelException("fora", 503, null, null));
        central.respostasStatus.add(new CentralErroClienteException(404, "NAO_ENCONTRADO"));

        processar();
        processar();

        assertThat(List.of(a.id(), b.id())).allSatisfy(id -> {
            assertThat(dados(id).status()).isEqualTo(StatusOperacao.PENDENTE);
            assertThat(dados(id).tentativasConsulta()).isEqualTo(1);
            assertThat(dados(id).proximaTentativaEm()).isEqualTo(T0.plusSeconds(2));
            assertThat(tipos(id)).containsExactly(TipoEvento.CONSULTA_FALHOU);
        });
    }

    @Test
    void estourandoAsTentativasExpira() {
        Operacao op = pendente();
        central.respostasStatus.add(new StatusCentral.Pendente(Duration.ofSeconds(1)));

        for (int i = 0; i < 3; i++) {
            clock.avancar(Duration.ofMinutes(1));
            processar();
        }

        assertThat(dados(op.id()).status()).isEqualTo(StatusOperacao.EXPIRADA);
        assertThat(tipos(op.id())).containsExactly(TipoEvento.OPERACAO_EXPIRADA);
        clock.avancar(Duration.ofMinutes(1));
        assertThat(processar()).as("EXPIRADA sai da fila").isEmpty();
        assertThat(central.consultas).hasSize(3);
    }

    @Test
    void estourandoOPrazoExpira() {
        Operacao op = pendente();
        central.respostasStatus.add(new StatusCentral.Pendente(Duration.ofSeconds(1)));
        clock.avancar(Duration.ofMinutes(11));

        processar();

        assertThat(dados(op.id()).status()).isEqualTo(StatusOperacao.EXPIRADA);
    }
}
