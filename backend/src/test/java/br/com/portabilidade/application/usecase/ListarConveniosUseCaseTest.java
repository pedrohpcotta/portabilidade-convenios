package br.com.portabilidade.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.port.in.Convenio;
import br.com.portabilidade.application.port.out.central.CentralIndisponivelException;
import br.com.portabilidade.application.port.out.central.ConvenioCentral;
import br.com.portabilidade.support.FakeCentral;
import br.com.portabilidade.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

/** T4.2 — cache em memória de 10 min do GET /convenios (05 §Convênios). */
class ListarConveniosUseCaseTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-03T22:00:00Z"),
            ZoneId.of("America/Sao_Paulo"));
    private final FakeCentral central = new FakeCentral();
    private final ListarConveniosUseCase useCase = new ListarConveniosUseCase(central, clock);

    @Test
    void deveBuscarNaCentralNaPrimeiraChamadaEServirDoCacheDentroDosDezMinutos() {
        central.convenios = List.of(new ConvenioCentral("CONV-001", "Estado"));

        List<Convenio> primeira = useCase.listar();
        clock.avancar(Duration.ofMinutes(10).minusSeconds(1));
        List<Convenio> segunda = useCase.listar();

        assertThat(primeira).containsExactly(new Convenio("CONV-001", "Estado"));
        assertThat(segunda).isEqualTo(primeira);
        assertThat(central.chamadasConvenios).isEqualTo(1);
    }

    @Test
    void deveBuscarDeNovoQuandoOCacheExpira() {
        central.convenios = List.of(new ConvenioCentral("CONV-001", "Estado"));
        useCase.listar();

        clock.avancar(Duration.ofMinutes(10));
        central.convenios = List.of(new ConvenioCentral("CONV-002", "Prefeitura"));
        List<Convenio> depois = useCase.listar();

        assertThat(depois).containsExactly(new Convenio("CONV-002", "Prefeitura"));
        assertThat(central.chamadasConvenios).isEqualTo(2);
    }

    @Test
    void falhaDaCentralNaoEntraNoCache() {
        central.falhaConvenios = new CentralIndisponivelException("fora", 503, null, null);
        assertThatThrownBy(useCase::listar).isInstanceOf(CentralIndisponivelException.class);

        central.falhaConvenios = null;
        central.convenios = List.of(new ConvenioCentral("CONV-001", "Estado"));

        assertThat(useCase.listar()).hasSize(1);
        assertThat(central.chamadasConvenios).isEqualTo(2);
    }

    @Test
    void invalidarCacheForcaNovaBusca() {
        central.convenios = List.of(new ConvenioCentral("CONV-001", "Estado"));
        useCase.listar();

        useCase.invalidarCache();
        useCase.listar();

        assertThat(central.chamadasConvenios).isEqualTo(2);
    }
}
