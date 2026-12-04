package br.com.centralconvenios.mock.simulation;

import br.com.centralconvenios.mock.simulation.DecisaoOperacao.ResultadoOperacao;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.random.RandomGenerator;
import org.springframework.stereotype.Service;

/** Sorteios da simulação, com {@link RandomGenerator} e {@link Clock} injetáveis (testes determinísticos). */
@Service
public class SimulacaoService {

    static final List<String> MOTIVOS_REJEICAO = List.of(
            "MARGEM_CONSIGNAVEL_INSUFICIENTE",
            "PARCELA_LIQUIDADA_PELO_CEDENTE",
            "DIVERGENCIA_DADOS_BANCARIOS",
            "CEDENTE_NAO_ANUIU");

    private final SimulacaoProperties padrao;
    private final AtomicReference<SimulacaoProperties> config;
    private final RandomGenerator random;
    private final Clock clock;

    public SimulacaoService(SimulacaoProperties padrao, RandomGenerator random, Clock clock) {
        this.padrao = padrao;
        this.config = new AtomicReference<>(padrao);
        this.random = random;
        this.clock = clock;
    }

    public SimulacaoProperties config() {
        return config.get();
    }

    /** Latência até a confirmação e resultado (taxaRejeicao), decididos já no aceite. */
    public DecisaoOperacao decidir() {
        SimulacaoProperties atual = config.get();
        long latencia = atual.latenciaMinMs()
                + random.nextLong(atual.latenciaMaxMs() - atual.latenciaMinMs() + 1);
        boolean rejeita = random.nextDouble() < atual.taxaRejeicao();
        return rejeita
                ? new DecisaoOperacao(ResultadoOperacao.REJEITADA,
                        MOTIVOS_REJEICAO.get(random.nextInt(MOTIVOS_REJEICAO.size())),
                        clock.instant().plusMillis(latencia))
                : new DecisaoOperacao(ResultadoOperacao.CONFIRMADA, null, clock.instant().plusMillis(latencia));
    }

    public void atualizar(SimulacaoProperties nova) {
        config.set(nova);
    }

    public void restaurarPadrao() {
        config.set(padrao);
    }
}
