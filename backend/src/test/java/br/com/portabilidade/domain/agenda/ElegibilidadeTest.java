package br.com.portabilidade.domain.agenda;

import static br.com.portabilidade.domain.agenda.MotivoInelegibilidade.DATA_PASSADA;
import static br.com.portabilidade.domain.agenda.MotivoInelegibilidade.EM_OPERACAO_LOCAL;
import static br.com.portabilidade.domain.agenda.MotivoInelegibilidade.STATUS_NAO_ABERTA;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** U-08 — as três regras, a prioridade entre elas e "hoje" em America/Sao_Paulo. */
class ElegibilidadeTest {

    private static final LocalDate HOJE = LocalDate.parse("2026-12-03");

    private static Parcela parcela(StatusParcela status, LocalDate data) {
        return new Parcela("PAR-1", "CONV-001", "Governo", new BigDecimal("100.00"), data, status, "BANCO-ALFA");
    }

    @Test
    void parcelaAbertaFuturaENaoReservadaEElegivel() {
        assertThat(Elegibilidade.avaliar(parcela(StatusParcela.ABERTA, HOJE.plusDays(1)), HOJE, false)).isEmpty();
    }

    @ParameterizedTest(name = "status={0}, data=hoje{1}, local={2} → {3}")
    @CsvSource({
            // regras isoladas
            "EM_PORTABILIDADE, 1, false, STATUS_NAO_ABERTA",
            "PORTADA, 1, false, STATUS_NAO_ABERTA",
            "LIQUIDADA, 1, false, STATUS_NAO_ABERTA",
            "ABERTA, 0, false, DATA_PASSADA",
            "ABERTA, -1, false, DATA_PASSADA",
            "ABERTA, 1, true, EM_OPERACAO_LOCAL",
            // prioridade EM_OPERACAO_LOCAL > STATUS_NAO_ABERTA > DATA_PASSADA
            "EM_PORTABILIDADE, 1, true, EM_OPERACAO_LOCAL",
            "ABERTA, -1, true, EM_OPERACAO_LOCAL",
            "EM_PORTABILIDADE, -1, true, EM_OPERACAO_LOCAL",
            "PORTADA, -1, false, STATUS_NAO_ABERTA",
            "EM_PORTABILIDADE, 0, false, STATUS_NAO_ABERTA"
    })
    void deveAplicarAsRegrasNaOrdemDePrioridade(StatusParcela status, int diasAPartirDeHoje, boolean emOperacaoLocal,
                                                MotivoInelegibilidade esperado) {
        Optional<MotivoInelegibilidade> motivo =
                Elegibilidade.avaliar(parcela(status, HOJE.plusDays(diasAPartirDeHoje)), HOJE, emOperacaoLocal);

        assertThat(motivo).contains(esperado);
    }

    @Test
    void prioridadeSegueAOrdemDoEnum() {
        assertThat(MotivoInelegibilidade.values()).containsExactly(EM_OPERACAO_LOCAL, STATUS_NAO_ABERTA, DATA_PASSADA);
    }

    @Test
    void hojeEADataEmSaoPauloENaoEmUtc() {
        // 01:30 UTC de 04/12 ainda é 22:30 de 03/12 em São Paulo (UTC-3)
        Instant agora = Instant.parse("2026-12-04T01:30:00Z");
        LocalDate hoje = Elegibilidade.hoje(agora, ZoneId.of("America/Sao_Paulo"));

        assertThat(hoje).isEqualTo(HOJE);
        assertThat(Elegibilidade.avaliar(parcela(StatusParcela.ABERTA, LocalDate.parse("2026-12-04")), hoje, false))
                .isEmpty();
        assertThat(Elegibilidade.avaliar(parcela(StatusParcela.ABERTA, HOJE), hoje, false)).contains(DATA_PASSADA);
    }
}
