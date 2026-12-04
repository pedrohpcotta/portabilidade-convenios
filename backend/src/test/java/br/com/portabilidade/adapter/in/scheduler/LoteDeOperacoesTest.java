package br.com.portabilidade.adapter.in.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.application.port.in.ProcessamentoOperacaoException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/** MDC {@code operacaoId} nos workers: por operação processada, limpo no finally, sem vazar para a próxima. */
class LoteDeOperacoesTest {

    private static final String MDC_KEY = "operacaoId";

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    /** O que o "use case" viu no MDC: antes de reivindicar e durante o processamento. */
    private final List<String> antesDeReivindicar = new ArrayList<>();
    private final List<String> duranteOProcessamento = new ArrayList<>();

    @AfterEach
    void limpar() {
        MDC.clear();
    }

    /** Processador falso: reivindica os ids da fila em ordem; lança para os ids em {@code explodem}. */
    private LoteDeOperacoes.Processador processador(Deque<UUID> fila, Set<UUID> explodem) {
        return (somenteId, ignorar, aoReivindicar) -> {
            antesDeReivindicar.add(MDC.get(MDC_KEY));
            UUID id = somenteId.orElseGet(fila::poll);
            if (id == null) {
                return Optional.empty();
            }
            aoReivindicar.accept(id);
            duranteOProcessamento.add(MDC.get(MDC_KEY));
            if (explodem.contains(id)) {
                throw new ProcessamentoOperacaoException(id, new IllegalStateException("boom"));
            }
            return Optional.of(id);
        };
    }

    @Test
    void cadaOperacaoDoLoteTemOProprioOperacaoIdNoMdcELimpoDepois() {
        LoteDeOperacoes lote = new LoteDeOperacoes("teste", 10, processador(new ArrayDeque<>(List.of(a, b)), Set.of()));

        assertThat(lote.processar()).isEqualTo(2);

        assertThat(duranteOProcessamento).containsExactly(a.toString(), b.toString());
        assertThat(antesDeReivindicar).as("nada vaza de uma operação para a reivindicação da próxima").containsOnlyNulls();
        assertThat(MDC.get(MDC_KEY)).isNull();
    }

    @Test
    void mdcELimpoMesmoQuandoAOperacaoExplode() {
        LoteDeOperacoes lote = new LoteDeOperacoes("teste", 10,
                processador(new ArrayDeque<>(List.of(a, b)), Set.of(a)));

        assertThat(lote.processar()).isEqualTo(1);

        assertThat(duranteOProcessamento).containsExactly(a.toString(), b.toString());
        assertThat(antesDeReivindicar).containsOnlyNulls();
        assertThat(MDC.get(MDC_KEY)).isNull();
    }

    @Test
    void disparoPorIdColocaEDepoisRemoveOOperacaoId() {
        LoteDeOperacoes lote = new LoteDeOperacoes("teste", 10, processador(new ArrayDeque<>(), Set.of(b)));

        assertThat(lote.processarUma(a)).isTrue();
        assertThat(MDC.get(MDC_KEY)).isNull();
        assertThat(lote.processarUma(b)).isFalse();
        assertThat(MDC.get(MDC_KEY)).isNull();

        assertThat(duranteOProcessamento).containsExactly(a.toString(), b.toString());
    }

    @Test
    void preservaOMdcDeQuemChamou() {
        MDC.put("correlationId", "corr-1");
        LoteDeOperacoes lote = new LoteDeOperacoes("teste", 10, processador(new ArrayDeque<>(List.of(a)), Set.of()));

        lote.processar();

        assertThat(MDC.get("correlationId")).isEqualTo("corr-1");
        assertThat(MDC.get(MDC_KEY)).isNull();
    }
}
