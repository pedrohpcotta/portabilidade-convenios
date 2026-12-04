package br.com.centralconvenios.mock.agenda;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.centralconvenios.mock.store.ParcelaMock;
import br.com.centralconvenios.mock.store.StatusParcela;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** M-05 — agenda determinística (04 §Geração da agenda). */
class AgendaGeneratorTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 12, 3);

    private final AgendaGenerator generator = new AgendaGenerator();

    @Test
    void deveGerarAMesmaAgendaParaOMesmoBeneficiarioEConvenio() {
        assertThat(generator.gerar("12345678900", "CONV-001", HOJE))
                .isEqualTo(generator.gerar("12345678900", "CONV-001", HOJE));
    }

    @Test
    void deveGerarAgendasDiferentesParaBeneficiariosDiferentes() {
        List<String> idsA = ids(generator.gerar("12345678900", "CONV-001", HOJE));
        List<String> idsB = ids(generator.gerar("98765432100", "CONV-001", HOJE));

        assertThat(idsA).doesNotContainAnyElementsOf(idsB);
    }

    @Test
    void deveGerarDe6a12ParcelasMensaisNoDia5APartirDoProximoMes() {
        IntStream.range(0, 50).forEach(i -> {
            List<ParcelaMock> parcelas = generator.gerar("BEN-" + i, "CONV-002", HOJE);

            assertThat(parcelas).hasSizeBetween(6, 12);
            for (int n = 0; n < parcelas.size(); n++) {
                assertThat(parcelas.get(n).dataDesconto()).isEqualTo(LocalDate.of(2027, 1, 5).plusMonths(n));
            }
        });
    }

    @Test
    void deveGerarValoresEntre120e900ComEscala2ECredorConhecido() {
        IntStream.range(0, 50).forEach(i -> generator.gerar("BEN-" + i, "CONV-003", HOJE).forEach(p -> {
            assertThat(p.valor()).isBetween(new BigDecimal("120.00"), new BigDecimal("900.00"));
            assertThat(p.valor().scale()).isEqualTo(2);
            assertThat(p.credorAtual()).isIn("BANCO-ALFA", "FINANCEIRA-BETA");
            assertThat(p.status()).isIn(StatusParcela.ABERTA, StatusParcela.EM_PORTABILIDADE);
            assertThat(p.parcelaId()).startsWith("PAR-").hasSize(40);
        }));
    }

    @Test
    void deveGerarCercaDe15PorcentoEmPortabilidade() {
        List<ParcelaMock> todas = IntStream.range(0, 300)
                .boxed()
                .flatMap(i -> generator.gerar("BEN-" + i, "CONV-004", HOJE).stream())
                .toList();
        long emPortabilidade = todas.stream().filter(p -> p.status() == StatusParcela.EM_PORTABILIDADE).count();

        assertThat((double) emPortabilidade / todas.size()).isBetween(0.10, 0.20);
    }

    @Test
    void deveGerarIdsDeterministicosEUnicos() {
        List<String> ids = ids(generator.gerar("12345678900", "CONV-001", HOJE));

        assertThat(ids).doesNotHaveDuplicates();
        assertThat(ids.getFirst()).isEqualTo(AgendaGenerator.parcelaId("12345678900", "CONV-001", 1));
    }

    private static List<String> ids(List<ParcelaMock> parcelas) {
        return parcelas.stream().map(ParcelaMock::parcelaId).toList();
    }
}
