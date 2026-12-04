package br.com.portabilidade.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.port.in.ProcessamentoOperacaoException;
import br.com.portabilidade.application.port.out.central.CentralErroClienteException;
import br.com.portabilidade.application.port.out.central.CentralIndisponivelException;
import br.com.portabilidade.application.port.out.central.CentralRejeicaoException;
import br.com.portabilidade.application.port.out.central.CentralRespostaInvalidaException;
import br.com.portabilidade.application.port.out.central.CentralTimeoutException;
import br.com.portabilidade.application.port.out.central.EnvioAceito;
import br.com.portabilidade.application.port.out.central.EnvioOperacao;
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

/** T5.1 — classificação das respostas do envio (D47), reivindicação (D43) e falha inesperada (D44), com fakes. */
class EnviarOperacaoUseCaseTest {

    private static final Instant T0 = Instant.parse("2026-12-03T15:00:00Z");
    private static final ContaRecebimento CONTA = new ContaRecebimento("341", "1234", "56789-0");
    private static final ConfiguracaoWorkers CONFIG = new ConfiguracaoWorkers(new LimitesEnvio(3),
            new BackoffPolicy(Duration.ofSeconds(1), Duration.ofSeconds(30)),
            new LimitesConsulta(30, Duration.ofMinutes(10)),
            new BackoffPolicy(Duration.ofSeconds(2), Duration.ofSeconds(30)));

    private final MutableClock clock = new MutableClock(T0, ZoneId.of("America/Sao_Paulo"));
    private final FakeOperacoes operacoes = new FakeOperacoes();
    private final FakeEventos eventos = new FakeEventos();
    private final FakeCentral central = new FakeCentral();
    private final EnviarOperacaoUseCase useCase = new EnviarOperacaoUseCase(operacoes, eventos, central,
            TransactionOperations.withoutTransaction(), clock, new RandomNoTeto(), CONFIG);

    private Operacao solicitada() {
        OperacaoCriada criada = Operacao.solicitar(UUID.randomUUID(), UUID.randomUUID().toString(), "a".repeat(64),
                "12345678900", List.of(new ParcelaOperacao("PAR-1", "CONV-001", new BigDecimal("350.25"),
                        LocalDate.parse("2027-01-05"))), "NOVA-CREDORA-SA", CONTA, T0);
        operacoes.salvar(criada.operacao());
        return criada.operacao();
    }

    private DadosOperacao dados(UUID id) {
        return operacoes.buscarPorId(id).orElseThrow().dados();
    }

    private List<EventoOperacao> trilha(UUID id) {
        return eventos.listarPorOperacao(id);
    }

    private Optional<UUID> processar() {
        return useCase.processarProxima(Optional.empty(), Set.of());
    }

    @Test
    void aceiteVaiParaPendenteComProtocoloEPrimeiraConsultaNoBaseDelay() {
        Operacao op = solicitada();
        central.respostasEnvio.add(new EnvioAceito("PROT-1", false));

        assertThat(processar()).contains(op.id());

        DadosOperacao d = dados(op.id());
        assertThat(d.status()).isEqualTo(StatusOperacao.PENDENTE);
        assertThat(d.protocolo()).isEqualTo("PROT-1");
        assertThat(d.proximaTentativaEm()).isEqualTo(T0.plusSeconds(2));
        assertThat(d.prazoConsultaAte()).isEqualTo(T0.plus(Duration.ofMinutes(10)));
        assertThat(trilha(op.id())).singleElement().satisfies(e -> {
            assertThat(e.tipo()).isEqualTo(TipoEvento.ENVIO_ACEITO);
            assertThat(e.detalhe()).containsEntry("replay", false);
        });
        EnvioOperacao enviado = central.envios.get(0);
        assertThat(enviado.idempotencyKey()).as("Idempotency-Key = id da operação").isEqualTo(op.id());
        assertThat(enviado.parcelaIds()).containsExactly("PAR-1");
        assertThat(enviado.credorCessionario()).isEqualTo("NOVA-CREDORA-SA");
        assertThat(enviado.conta()).isEqualTo(CONTA);
    }

    @Test
    void aceiteComoReplayFicaNoEvento() {
        Operacao op = solicitada();
        central.respostasEnvio.add(new EnvioAceito("PROT-1", true));

        processar();

        assertThat(trilha(op.id()).get(0).detalhe()).containsEntry("replay", true);
    }

    @Test
    void rejeicao422VaiParaRejeitadaNaFaseEnvio() {
        Operacao op = solicitada();
        central.respostasEnvio.add(new CentralRejeicaoException(422, "PARCELA_INDISPONIVEL", "indisponível"));

        processar();

        assertThat(dados(op.id()).status()).isEqualTo(StatusOperacao.REJEITADA);
        assertThat(dados(op.id()).motivoRejeicao()).isEqualTo("PARCELA_INDISPONIVEL");
        assertThat(trilha(op.id()).get(0).detalhe()).containsEntry("fase", "ENVIO").containsEntry("httpStatus", 422);
    }

    @Test
    void erroRetentavelAgendaNovaTentativaComBackoff() {
        Operacao op = solicitada();
        central.respostasEnvio.add(new CentralIndisponivelException("fora", 503, null, null));

        processar();

        DadosOperacao d = dados(op.id());
        assertThat(d.status()).isEqualTo(StatusOperacao.SOLICITADA);
        assertThat(d.tentativasEnvio()).isEqualTo(1);
        assertThat(d.proximaTentativaEm()).as("RandomNoTeto: delay(0) = base").isEqualTo(T0.plusSeconds(1));
        assertThat(trilha(op.id())).singleElement().satisfies(e -> {
            assertThat(e.tipo()).isEqualTo(TipoEvento.ENVIO_TENTATIVA_FALHOU);
            assertThat(e.detalhe().get("erro")).asString().contains("CENTRAL_INDISPONIVEL");
        });
    }

    @Test
    void retryAfterMaiorQueOBackoffPrevalece() {
        Operacao op = solicitada();
        central.respostasEnvio.add(new CentralIndisponivelException("429", 429, Duration.ofSeconds(30), null));

        processar();

        assertThat(dados(op.id()).proximaTentativaEm()).isEqualTo(T0.plusSeconds(30));
    }

    @Test
    void timeoutERespostaInvalidaSaoRetentaveis() {
        Operacao a = solicitada();
        Operacao b = solicitada();
        central.respostasEnvio.add(new CentralTimeoutException("timeout", null, null));
        central.respostasEnvio.add(new CentralRespostaInvalidaException("assinatura", 202, null));

        processar();
        processar();

        assertThat(List.of(dados(a.id()), dados(b.id()))).allSatisfy(d -> {
            assertThat(d.status()).isEqualTo(StatusOperacao.SOLICITADA);
            assertThat(d.tentativasEnvio()).isEqualTo(1);
        });
    }

    @Test
    void ultimaTentativaRetentavelVaiParaFalhaEnvio() {
        Operacao op = solicitada();
        central.respostasEnvio.add(new CentralIndisponivelException("fora", 503, null, null));

        for (int i = 0; i < 3; i++) {
            clock.avancar(Duration.ofMinutes(1));
            processar();
        }

        assertThat(dados(op.id()).status()).isEqualTo(StatusOperacao.FALHA_ENVIO);
        assertThat(trilha(op.id())).extracting(EventoOperacao::tipo).containsExactly(
                TipoEvento.ENVIO_TENTATIVA_FALHOU, TipoEvento.ENVIO_TENTATIVA_FALHOU,
                TipoEvento.ENVIO_FALHOU_DEFINITIVO);
        assertThat(trilha(op.id()).get(2).detalhe()).containsEntry("motivo", "TENTATIVAS_ESGOTADAS");
    }

    @Test
    void erroDoClienteOuRejeicaoQueNaoE422FalhaNaHora() {
        Operacao a = solicitada();
        Operacao b = solicitada();
        central.respostasEnvio.add(new CentralErroClienteException(400, "REQUISICAO_INVALIDA"));
        central.respostasEnvio.add(new CentralRejeicaoException(403, "AUTORIZACAO_NAO_ENCONTRADA", "sem opt-in"));

        processar();
        processar();

        assertThat(List.of(a.id(), b.id())).allSatisfy(id -> {
            assertThat(dados(id).status()).isEqualTo(StatusOperacao.FALHA_ENVIO);
            assertThat(dados(id).tentativasEnvio()).isEqualTo(1);
            assertThat(trilha(id).get(0).detalhe()).containsEntry("motivo", "NAO_RETENTAVEL");
        });
    }

    @Test
    void naoProcessaOperacaoAindaNaoVencidaNemIgnoradaNemDeOutroId() {
        Operacao op = solicitada();
        central.respostasEnvio.add(new EnvioAceito("PROT-1", false));

        assertThat(useCase.processarProxima(Optional.empty(), Set.of(op.id()))).isEmpty();
        assertThat(useCase.processarProxima(Optional.of(UUID.randomUUID()), Set.of())).isEmpty();
        clock.definir(T0.minusSeconds(1));
        assertThat(processar()).isEmpty();
        assertThat(central.envios).isEmpty();

        clock.definir(T0);
        assertThat(useCase.processarProxima(Optional.of(op.id()), Set.of())).contains(op.id());
    }

    @Test
    void falhaInesperadaSaiComoProcessamentoOperacaoComOId() {
        Operacao op = solicitada();
        central.respostasEnvio.add(new IllegalStateException("bug"));

        assertThatThrownBy(this::processar).isInstanceOfSatisfying(ProcessamentoOperacaoException.class, e -> {
            assertThat(e.operacaoId()).isEqualTo(op.id());
            assertThat(e.getCause()).hasMessage("bug");
        });
        assertThat(trilha(op.id())).isEmpty();
    }
}
