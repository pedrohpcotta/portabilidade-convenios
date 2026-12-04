package br.com.portabilidade.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.erro.AutorizacaoAusenteException;
import br.com.portabilidade.application.port.in.ConsultarAgenda.AgendaConsultada;
import br.com.portabilidade.application.port.in.ConsultarAgenda.ParcelaAgenda;
import br.com.portabilidade.application.port.out.central.ConvenioCentral;
import br.com.portabilidade.application.port.out.central.ParcelaCentral;
import br.com.portabilidade.domain.agenda.MotivoInelegibilidade;
import br.com.portabilidade.domain.agenda.StatusParcela;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.ParcelaOperacao;
import br.com.portabilidade.support.FakeAutorizacoes;
import br.com.portabilidade.support.FakeCentral;
import br.com.portabilidade.support.FakeOperacoes;
import br.com.portabilidade.support.MutableClock;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** T4.3 — agenda + reservas locais + elegibilidade (CA-02.1..02.4) com "hoje" na zona de negócio. */
class ConsultarAgendaUseCaseTest {

    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo");
    /** 23:30 de 03/12 em São Paulo; em UTC já é 04/12. */
    private static final Instant QUASE_MEIA_NOITE_SP = Instant.parse("2026-12-04T02:30:00Z");

    private final MutableClock clock = new MutableClock(QUASE_MEIA_NOITE_SP, SP);
    private final FakeCentral central = new FakeCentral();
    private final FakeAutorizacoes autorizacoes = new FakeAutorizacoes();
    private final FakeOperacoes operacoes = new FakeOperacoes();
    private final ConsultarAgendaUseCase useCase = new ConsultarAgendaUseCase(
            new AvaliacaoAgenda(autorizacoes, central, operacoes, clock,
                    new ConfiguracaoAplicacao(SP, "NOVA-CREDORA-SA", "v1")),
            new ListarConveniosUseCase(central, clock));

    private static ParcelaCentral parcela(String id, StatusParcela status, String data) {
        return new ParcelaCentral(id, "CONV-001", new BigDecimal("350.25"), LocalDate.parse(data), status, "BANCO-ALFA");
    }

    @Test
    void semAutorizacaoLocalLanca403SemChamarACentral() {
        assertThatThrownBy(() -> useCase.consultar("123")).isInstanceOf(AutorizacaoAusenteException.class);
        assertThat(central.agendasConsultadas).isEmpty();
    }

    @Test
    void hojeEADataDeNegocioEmSaoPauloENaoEmUtc() {
        autorizacoes.com("123", "CONV-001");
        central.convenios = List.of(new ConvenioCentral("CONV-001", "Estado"));
        central.agenda = List.of(
                parcela("PAR-AMANHA-SP", StatusParcela.ABERTA, "2026-12-04"),
                parcela("PAR-HOJE-SP", StatusParcela.ABERTA, "2026-12-03"));

        AgendaConsultada agenda = useCase.consultar("123");

        assertThat(agenda.parcelas()).extracting(ParcelaAgenda::parcelaId, ParcelaAgenda::elegivel,
                        ParcelaAgenda::motivoInelegibilidade)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("PAR-HOJE-SP", false, MotivoInelegibilidade.DATA_PASSADA),
                        org.assertj.core.groups.Tuple.tuple("PAR-AMANHA-SP", true, null));
        assertThat(agenda.consultadaEm()).isEqualTo(QUASE_MEIA_NOITE_SP);
        assertThat(agenda.beneficiarioId()).isEqualTo("123");
    }

    @Test
    void reservaLocalTemPrioridadeEOrdenaPorDataComNomeDoConvenio() {
        autorizacoes.com("123", "CONV-001");
        central.convenios = List.of(new ConvenioCentral("CONV-001", "Governo do Estado"));
        central.agenda = List.of(
                parcela("PAR-C", StatusParcela.ABERTA, "2027-03-05"),
                parcela("PAR-A", StatusParcela.EM_PORTABILIDADE, "2027-01-05"),
                parcela("PAR-B", StatusParcela.LIQUIDADA, "2026-11-05"));
        operacoes.salvar(Operacao.solicitar(UUID.randomUUID(), UUID.randomUUID().toString(), "a".repeat(64), "123",
                List.of(new ParcelaOperacao("PAR-A", "CONV-001", new BigDecimal("350.25"), LocalDate.parse("2027-01-05"))),
                "NOVA-CREDORA-SA", new ContaRecebimento("341", "1234", "56789-0"), QUASE_MEIA_NOITE_SP).operacao());

        List<ParcelaAgenda> parcelas = useCase.consultar("123").parcelas();

        assertThat(parcelas).extracting(ParcelaAgenda::parcelaId).containsExactly("PAR-B", "PAR-A", "PAR-C");
        assertThat(parcelas).extracting(ParcelaAgenda::motivoInelegibilidade).containsExactly(
                MotivoInelegibilidade.STATUS_NAO_ABERTA, MotivoInelegibilidade.EM_OPERACAO_LOCAL, null);
        assertThat(parcelas).extracting(ParcelaAgenda::convenioNome).containsOnly("Governo do Estado");
        assertThat(parcelas.get(0).credorAtual()).isEqualTo("BANCO-ALFA");
    }
}
