package br.com.portabilidade.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import br.com.portabilidade.application.erro.AutorizacaoAusenteException;
import br.com.portabilidade.application.erro.IdempotencyKeyObrigatoriaException;
import br.com.portabilidade.application.erro.IdempotencyKeyReutilizadaException;
import br.com.portabilidade.application.erro.ParcelaEmOutraOperacaoException;
import br.com.portabilidade.application.erro.ParcelaInelegivelException;
import br.com.portabilidade.application.erro.ParcelasInvalidasException;
import br.com.portabilidade.application.port.in.IniciarPortabilidade.ResultadoSolicitacao;
import br.com.portabilidade.application.port.in.IniciarPortabilidade.SolicitacaoPortabilidade;
import br.com.portabilidade.application.port.out.UnicidadeVioladaException.Restricao;
import br.com.portabilidade.application.port.out.central.CentralIndisponivelException;
import br.com.portabilidade.application.port.out.central.ParcelaCentral;
import br.com.portabilidade.domain.agenda.StatusParcela;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.EventoRegistrado;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.ParcelaOperacao;
import br.com.portabilidade.domain.operacao.RequestHash;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import br.com.portabilidade.domain.operacao.TipoEvento;
import br.com.portabilidade.support.FakeAutorizacoes;
import br.com.portabilidade.support.FakeCentral;
import br.com.portabilidade.support.FakeEventos;
import br.com.portabilidade.support.FakeNotificador;
import br.com.portabilidade.support.FakeOperacoes;
import br.com.portabilidade.support.MutableClock;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionOperations;

/** T4.4 — regras do POST /operacoes com fakes: ordem D33, idempotência e os dois caminhos de corrida (D30). */
class IniciarPortabilidadeUseCaseTest {

    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo");
    private static final Instant AGORA = Instant.parse("2026-12-03T15:00:00Z");
    private static final String BENEF = "12345678900";
    private static final String CHAVE = "3f0b8f2e-6a1c-4c4e-9a65-1f2d3c4b5a69";
    private static final ContaRecebimento CONTA = new ContaRecebimento("341", "1234", "56789-0");

    private final MutableClock clock = new MutableClock(AGORA, SP);
    private final FakeCentral central = new FakeCentral();
    private final FakeAutorizacoes autorizacoes = new FakeAutorizacoes();
    private final FakeOperacoes operacoes = new FakeOperacoes();
    private final FakeEventos eventos = new FakeEventos();
    private final FakeNotificador notificador = new FakeNotificador();
    private final ConfiguracaoAplicacao config = new ConfiguracaoAplicacao(SP, "NOVA-CREDORA-SA", "v1");
    private final IniciarPortabilidadeUseCase useCase = new IniciarPortabilidadeUseCase(operacoes, eventos,
            notificador, new AvaliacaoAgenda(autorizacoes, central, operacoes, clock, config),
            TransactionOperations.withoutTransaction(), clock, config);

    private static ParcelaCentral parcela(String id, StatusParcela status, String data, String valor) {
        return new ParcelaCentral(id, "CONV-001", new BigDecimal(valor), LocalDate.parse(data), status, "BANCO-ALFA");
    }

    @BeforeEach
    void agendaPadrao() {
        autorizacoes.com(BENEF, "CONV-001");
        central.agenda = List.of(
                parcela("PAR-1", StatusParcela.ABERTA, "2027-01-05", "350.25"),
                parcela("PAR-2", StatusParcela.ABERTA, "2027-02-05", "350.25"),
                parcela("PAR-3", StatusParcela.EM_PORTABILIDADE, "2027-03-05", "200.00"),
                parcela("PAR-HOJE", StatusParcela.ABERTA, "2026-12-03", "100.00"));
    }

    private static SolicitacaoPortabilidade pedido(String chave, ContaRecebimento conta, String... parcelas) {
        return new SolicitacaoPortabilidade(chave, BENEF, List.of(parcelas), conta);
    }

    private ResultadoSolicitacao solicitar(String... parcelas) {
        return useCase.solicitar(pedido(CHAVE, CONTA, parcelas));
    }

    private void nadaFoiCriado() {
        assertThat(operacoes.porId).isEmpty();
        assertThat(eventos.total()).isZero();
        assertThat(notificador.notificadas).isEmpty();
    }

    // ---------- caminho feliz ----------

    @Test
    void criaOperacaoSolicitadaComSnapshotDaAgendaENotifica() {
        ResultadoSolicitacao r = solicitar("PAR-2", "PAR-1");

        assertThat(r.replay()).isFalse();
        Operacao op = r.operacao().operacao();
        DadosOperacao d = op.dados();
        assertThat(d.status()).isEqualTo(StatusOperacao.SOLICITADA);
        assertThat(d.idempotencyKey()).isEqualTo(CHAVE);
        assertThat(d.requestHash()).isEqualTo(RequestHash.calcular(BENEF, List.of("PAR-1", "PAR-2"), CONTA));
        assertThat(d.credorCessionario()).isEqualTo("NOVA-CREDORA-SA");
        assertThat(d.contaRecebimento()).isEqualTo(CONTA);
        assertThat(d.parcelas()).containsExactly(
                new ParcelaOperacao("PAR-2", "CONV-001", new BigDecimal("350.25"), LocalDate.parse("2027-02-05")),
                new ParcelaOperacao("PAR-1", "CONV-001", new BigDecimal("350.25"), LocalDate.parse("2027-01-05")));
        assertThat(d.criadaEm()).isEqualTo(AGORA);
        assertThat(operacoes.porId).containsOnlyKeys(op.id());
        assertThat(r.operacao().eventos()).extracting(e -> e.evento().tipo())
                .containsExactly(TipoEvento.OPERACAO_SOLICITADA);
        assertThat(notificador.notificadas).containsExactly(op.id());
        assertThat(central.agendasConsultadas).containsExactly(BENEF);
    }

    @Test
    void chaveEmMaiusculasENormalizadaParaOFormatoCanonico() {
        ResultadoSolicitacao r = useCase.solicitar(pedido(CHAVE.toUpperCase(), CONTA, "PAR-1"));

        assertThat(r.operacao().operacao().dados().idempotencyKey()).isEqualTo(CHAVE);
        assertThat(solicitar("PAR-1").replay()).isTrue();
    }

    // ---------- validações antes de tudo (D33) ----------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "abc", "1-1-1-1-1", "3f0b8f2e6a1c4c4e9a651f2d3c4b5a69"})
    void chaveAusenteOuQueNaoEUuidCanonico(String chave) {
        assertThatThrownBy(() -> useCase.solicitar(pedido(chave, CONTA, "PAR-1")))
                .isInstanceOf(IdempotencyKeyObrigatoriaException.class);
        assertThat(central.agendasConsultadas).isEmpty();
    }

    @Test
    void listaVaziaOuNulaDeParcelas() {
        for (List<String> parcelas : java.util.Arrays.asList(List.<String>of(), null)) {
            ParcelasInvalidasException ex = catchThrowableOfType(ParcelasInvalidasException.class,
                    () -> useCase.solicitar(new SolicitacaoPortabilidade(CHAVE, BENEF, parcelas, CONTA)));
            assertThat(ex.problema()).isEqualTo(ParcelasInvalidasException.Problema.VAZIAS);
        }
        assertThat(central.agendasConsultadas).isEmpty();
        nadaFoiCriado();
    }

    @Test
    void parcelaRepetidaNaLista() {
        ParcelasInvalidasException ex = catchThrowableOfType(ParcelasInvalidasException.class,
                () -> solicitar("PAR-1", "PAR-2", "PAR-1"));

        assertThat(ex.problema()).isEqualTo(ParcelasInvalidasException.Problema.DUPLICADA);
        assertThat(central.agendasConsultadas).isEmpty();
    }

    // ---------- idempotência (RNF-02) ----------

    @Test
    void replayComOMesmoPayloadNaoChamaACentralERegistraEventoDeDuplicata() {
        UUID id = solicitar("PAR-1", "PAR-2").operacao().operacao().id();
        central.falhaAgenda = new CentralIndisponivelException("fora", 503, null, null);

        ResultadoSolicitacao replay = solicitar("PAR-2", "PAR-1");

        assertThat(replay.replay()).isTrue();
        assertThat(replay.operacao().operacao().id()).isEqualTo(id);
        assertThat(replay.operacao().eventos()).extracting(e -> e.evento().tipo())
                .containsExactly(TipoEvento.OPERACAO_SOLICITADA, TipoEvento.REQUISICAO_DUPLICADA_IGNORADA);
        assertThat(replay.operacao().eventos().get(1).evento().detalhe()).containsEntry("idempotencyKey", CHAVE);
        assertThat(central.agendasConsultadas).hasSize(1);
        assertThat(notificador.notificadas).containsExactly(id);
        assertThat(operacoes.porId).hasSize(1);
    }

    @Test
    void mesmaChaveComOutroPayloadEReutilizacaoSemChamarACentral() {
        solicitar("PAR-1");

        assertThatThrownBy(() -> useCase.solicitar(pedido(CHAVE, new ContaRecebimento("237", "1234", "56789-0"),
                "PAR-1"))).isInstanceOf(IdempotencyKeyReutilizadaException.class);
        assertThat(central.agendasConsultadas).hasSize(1);
        assertThat(eventos.total()).isEqualTo(1);
    }

    // ---------- autorização, Central e elegibilidade ----------

    @Test
    void semAutorizacaoLocalNaoChamaACentral() {
        autorizacoes.salvas.clear();

        assertThatThrownBy(() -> solicitar("PAR-1")).isInstanceOf(AutorizacaoAusenteException.class);
        assertThat(central.agendasConsultadas).isEmpty();
        nadaFoiCriado();
    }

    @Test
    void falhaDaCentralNaoCriaNada() {
        central.falhaAgenda = new CentralIndisponivelException("fora", 503, null, null);

        assertThatThrownBy(() -> solicitar("PAR-1")).isInstanceOf(CentralIndisponivelException.class);
        nadaFoiCriado();
    }

    @Test
    void parcelaReservadaLocalmenteVem409AntesDaInelegibilidade() {
        Operacao outra = Operacao.solicitar(UUID.randomUUID(), UUID.randomUUID().toString(), "b".repeat(64), BENEF,
                List.of(new ParcelaOperacao("PAR-3", "CONV-001", new BigDecimal("200.00"),
                        LocalDate.parse("2027-03-05"))), "NOVA-CREDORA-SA", CONTA, AGORA).operacao();
        operacoes.salvar(outra);

        ParcelaEmOutraOperacaoException ex = catchThrowableOfType(ParcelaEmOutraOperacaoException.class,
                () -> solicitar("PAR-HOJE", "PAR-3"));

        assertThat(ex.parcelaIds()).containsExactly("PAR-3");
        assertThat(operacoes.porId).containsOnlyKeys(outra.id());
    }

    @Test
    void parcelaInelegivelOuForaDaAgenda() {
        assertThat(motivo("PAR-1", "PAR-3")).isEqualTo("PAR-3:STATUS_NAO_ABERTA");
        assertThat(motivo("PAR-HOJE")).isEqualTo("PAR-HOJE:DATA_PASSADA");
        assertThat(motivo("PAR-1", "PAR-NAO-EXISTE")).isEqualTo("PAR-NAO-EXISTE:NAO_ENCONTRADA_NA_AGENDA");
        nadaFoiCriado();
    }

    private String motivo(String... parcelas) {
        ParcelaInelegivelException ex = catchThrowableOfType(ParcelaInelegivelException.class,
                () -> solicitar(parcelas));
        return ex.parcelaId() + ":" + ex.motivo();
    }

    // ---------- corrida perdida (D30): a violação chega depois da pré-checagem ----------

    private Operacao vencedora(ContaRecebimento conta) {
        return Operacao.solicitar(UUID.randomUUID(), CHAVE, RequestHash.calcular(BENEF, List.of("PAR-1"), conta),
                BENEF, List.of(new ParcelaOperacao("PAR-1", "CONV-001", new BigDecimal("350.25"),
                        LocalDate.parse("2027-01-05"))), "NOVA-CREDORA-SA", conta, AGORA).operacao();
    }

    @Test
    void perdedorDaCorridaNaChaveComMesmoPayloadViraReplayComEventoDeDuplicata() {
        Operacao vencedora = vencedora(CONTA);
        operacoes.vencedoraDaCorrida = vencedora;
        operacoes.restricaoDaCorrida = Restricao.IDEMPOTENCY_KEY;

        ResultadoSolicitacao r = solicitar("PAR-1");

        assertThat(r.replay()).isTrue();
        assertThat(r.operacao().operacao().id()).isEqualTo(vencedora.id());
        assertThat(eventos.listarRegistrados(vencedora.id())).extracting(EventoRegistrado::evento)
                .extracting(e -> e.tipo()).containsExactly(TipoEvento.REQUISICAO_DUPLICADA_IGNORADA);
        assertThat(notificador.notificadas).isEmpty();
        assertThat(operacoes.porId).containsOnlyKeys(vencedora.id());
    }

    @Test
    void perdedorDaCorridaNaChaveComOutroPayloadRecebeReutilizacao() {
        operacoes.vencedoraDaCorrida = vencedora(new ContaRecebimento("237", "4321", "11111-1"));
        operacoes.restricaoDaCorrida = Restricao.IDEMPOTENCY_KEY;

        assertThatThrownBy(() -> solicitar("PAR-1")).isInstanceOf(IdempotencyKeyReutilizadaException.class);
        assertThat(eventos.total()).isZero();
    }

    @Test
    void perdedorDaCorridaNaParcelaRecebe409ComAsParcelasReservadas() {
        Operacao outra = Operacao.solicitar(UUID.randomUUID(), UUID.randomUUID().toString(), "c".repeat(64), BENEF,
                List.of(new ParcelaOperacao("PAR-1", "CONV-001", new BigDecimal("350.25"),
                        LocalDate.parse("2027-01-05"))), "NOVA-CREDORA-SA", CONTA, AGORA).operacao();
        operacoes.vencedoraDaCorrida = outra;
        operacoes.restricaoDaCorrida = Restricao.PARCELA_ATIVA;

        ParcelaEmOutraOperacaoException ex = catchThrowableOfType(ParcelaEmOutraOperacaoException.class,
                () -> solicitar("PAR-1", "PAR-2"));

        assertThat(ex.parcelaIds()).containsExactly("PAR-1");
        assertThat(notificador.notificadas).isEmpty();
    }
}
