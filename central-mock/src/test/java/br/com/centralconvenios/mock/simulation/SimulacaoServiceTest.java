package br.com.centralconvenios.mock.simulation;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.centralconvenios.mock.simulation.DecisaoOperacao.ResultadoOperacao;
import br.com.centralconvenios.mock.support.RandomFixo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Sorteio das falhas e decisões (04 §Falhas aleatórias, D9/D12) — aqui as taxas SÃO o objeto do teste. */
class SimulacaoServiceTest {

    private static final Instant AGORA = Instant.parse("2026-12-03T22:00:00Z");

    private final RandomFixo random = new RandomFixo();
    private final Clock clock = Clock.fixed(AGORA, ZoneOffset.UTC);

    private SimulacaoService servico(boolean habilitada, double taxaRejeicao) {
        return new SimulacaoService(new SimulacaoProperties(habilitada, 0.10, 0.05, 0.05, 0.03, taxaRejeicao,
                3_000, 10_000, Duration.ofSeconds(5)), random, clock);
    }

    @ParameterizedTest(name = "u={0} em {1} → {2}")
    @CsvSource({
            "0.00, ENVIO_OPERACAO, INDISPONIVEL",
            "0.0999, AGENDA, INDISPONIVEL",
            "0.10, AGENDA, TIMEOUT",
            "0.1499, STATUS_OPERACAO, TIMEOUT",
            "0.15, ENVIO_OPERACAO, TIMEOUT_APOS_PROCESSAR",
            "0.1999, ENVIO_OPERACAO, TIMEOUT_APOS_PROCESSAR",
            "0.20, ENVIO_OPERACAO, RESPOSTA_INVALIDA",
            "0.2299, ENVIO_OPERACAO, RESPOSTA_INVALIDA",
            "0.23, ENVIO_OPERACAO, NENHUMA",
            // fora do POST de operação a faixa de timeout-após-processar não existe
            "0.15, AGENDA, RESPOSTA_INVALIDA",
            "0.1799, STATUS_OPERACAO, RESPOSTA_INVALIDA",
            "0.18, AGENDA, NENHUMA",
            "0.99, AGENDA, NENHUMA"
    })
    void deveSortearAFalhaPelaFaixaCumulativa(double u, EndpointSimulado endpoint, Falha esperada) {
        random.proximosDoubles(u);

        assertThat(servico(true, 0.0).sortearFalha(endpoint, "12345678900")).isEqualTo(esperada);
    }

    @Test
    void naoDeveSortearFalhaQuandoDesabilitada() {
        random.proximosDoubles(0.0);

        assertThat(servico(false, 0.0).sortearFalha(EndpointSimulado.AGENDA, "12345678900")).isEqualTo(Falha.NENHUMA);
    }

    @Test
    void cenarioDeterministicoNuncaSofreFalhaAleatoria() {
        random.proximosDoubles(0.0, 0.0, 0.0);

        assertThat(servico(true, 0.0).sortearFalha(EndpointSimulado.AGENDA, "REJ123")).isEqualTo(Falha.NENHUMA);
        assertThat(servico(true, 0.0).sortearFalha(EndpointSimulado.ENVIO_OPERACAO, "LENTO1")).isEqualTo(Falha.NENHUMA);
        assertThat(servico(true, 0.0).sortearFalha(EndpointSimulado.STATUS_OPERACAO, "INVALIDA9"))
                .isEqualTo(Falha.NENHUMA);
    }

    @Test
    void deveEscolherCorpoMalformadoOuAssinaturaErradaPeloSorteio() {
        random.proximoBoolean(true);
        assertThat(servico(true, 0.0).corpoMalformado()).isTrue();
        random.proximoBoolean(false);
        assertThat(servico(true, 0.0).corpoMalformado()).isFalse();
    }

    @Test
    void deveDecidirConfirmadaComLatenciaSorteadaQuandoNaoRejeita() {
        DecisaoOperacao decisao = servico(true, 0.0).decidir("12345678900");

        assertThat(decisao.resultado()).isEqualTo(ResultadoOperacao.CONFIRMADA);
        assertThat(decisao.motivoRejeicao()).isNull();
        assertThat(decisao.confirmarEm()).isEqualTo(AGORA.plusMillis(3_000));
    }

    @Test
    void deveDecidirRejeitadaPelaTaxaDeRejeicao() {
        random.proximosDoubles(0.5);

        DecisaoOperacao decisao = servico(true, 0.6).decidir("12345678900");

        assertThat(decisao.resultado()).isEqualTo(ResultadoOperacao.REJEITADA);
        assertThat(decisao.motivoRejeicao()).isEqualTo("MARGEM_CONSIGNAVEL_INSUFICIENTE");
    }

    @Test
    void cenarioRejSempreRejeitaPorMargemMesmoComTaxaZero() {
        DecisaoOperacao decisao = servico(true, 0.0).decidir("REJ123");

        assertThat(decisao.resultado()).isEqualTo(ResultadoOperacao.REJEITADA);
        assertThat(decisao.motivoRejeicao()).isEqualTo("MARGEM_CONSIGNAVEL_INSUFICIENTE");
    }

    @Test
    void cenariosIgnoramATaxaDeRejeicao() {
        random.proximosDoubles(0.0, 0.0);

        assertThat(servico(true, 1.0).decidir("TIMEOUT1").resultado()).isEqualTo(ResultadoOperacao.CONFIRMADA);
        assertThat(servico(true, 1.0).decidir("INVALIDA1").resultado()).isEqualTo(ResultadoOperacao.CONFIRMADA);
    }

    @Test
    void cenarioLentoConfirmaEm60Segundos() {
        DecisaoOperacao decisao = servico(true, 1.0).decidir("LENTO123");

        assertThat(decisao.resultado()).isEqualTo(ResultadoOperacao.CONFIRMADA);
        assertThat(decisao.confirmarEm()).isEqualTo(AGORA.plusSeconds(60));
    }
}
