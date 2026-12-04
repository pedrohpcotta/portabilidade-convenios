package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.port.in.Convenio;
import br.com.portabilidade.application.port.in.ListarConvenios;
import br.com.portabilidade.application.port.out.central.CentralConveniosPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Convênios da Central com cache em memória de 10 min (05 §Convênios). Falhas não entram no cache. Duas requisições
 * simultâneas com o cache vazio podem buscar as duas na Central: aceito, a lista é a mesma.
 */
@Service
public class ListarConveniosUseCase implements ListarConvenios {

    static final Duration VALIDADE = Duration.ofMinutes(10);

    private final CentralConveniosPort central;
    private final Clock clock;
    private volatile Cache cache;

    private record Cache(List<Convenio> convenios, Instant expiraEm) {
    }

    public ListarConveniosUseCase(CentralConveniosPort central, Clock clock) {
        this.central = central;
        this.clock = clock;
    }

    @Override
    public List<Convenio> listar() {
        Instant agora = clock.instant();
        Cache atual = cache;
        if (atual != null && agora.isBefore(atual.expiraEm())) {
            return atual.convenios();
        }
        List<Convenio> convenios = central.listarConvenios().stream()
                .map(c -> new Convenio(c.convenioId(), c.nome()))
                .toList();
        cache = new Cache(convenios, agora.plus(VALIDADE));
        return convenios;
    }

    /** Descarta o cache (a próxima chamada vai à Central). */
    public void invalidarCache() {
        cache = null;
    }
}
