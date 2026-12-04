package br.com.centralconvenios.mock.simulation;

import br.com.centralconvenios.mock.simulation.DecisaoOperacao.ResultadoOperacao;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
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
    static final String MOTIVO_REJ = "MARGEM_CONSIGNAVEL_INSUFICIENTE";
    static final Duration LATENCIA_LENTO = Duration.ofSeconds(60);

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

    /**
     * Um sorteio por requisição, com faixas cumulativas: indisponibilidade → timeout → timeout após processar
     * (só no POST de operação) → resposta inválida. Cenário determinístico ou simulação desabilitada → NENHUMA.
     */
    public Falha sortearFalha(EndpointSimulado endpoint, String beneficiarioId) {
        SimulacaoProperties atual = config.get();
        if (!atual.habilitada() || CenarioDeterministico.de(beneficiarioId).ativo()) {
            return Falha.NENHUMA;
        }
        // Limites acumulados em BigDecimal: em double, 0.10 + 0.05 = 0.15000000000000002 e a borda escorrega.
        BigDecimal u = BigDecimal.valueOf(random.nextDouble());
        BigDecimal limite = BigDecimal.valueOf(atual.taxaIndisponibilidade());
        if (u.compareTo(limite) < 0) {
            return Falha.INDISPONIVEL;
        }
        limite = limite.add(BigDecimal.valueOf(atual.taxaTimeout()));
        if (u.compareTo(limite) < 0) {
            return Falha.TIMEOUT;
        }
        if (endpoint == EndpointSimulado.ENVIO_OPERACAO) {
            limite = limite.add(BigDecimal.valueOf(atual.taxaTimeoutAposProcessar()));
            if (u.compareTo(limite) < 0) {
                return Falha.TIMEOUT_APOS_PROCESSAR;
            }
        }
        limite = limite.add(BigDecimal.valueOf(atual.taxaRespostaInvalida()));
        return u.compareTo(limite) < 0 ? Falha.RESPOSTA_INVALIDA : Falha.NENHUMA;
    }

    /** Resposta inválida: corpo truncado (true) ou assinatura errada (false), 50/50 (D9). */
    public boolean corpoMalformado() {
        return random.nextBoolean();
    }

    public Duration duracaoTimeout() {
        return config.get().duracaoTimeout();
    }

    /**
     * Latência até a confirmação e resultado, decididos já no aceite. Cenários ignoram a taxa de rejeição:
     * REJ sempre rejeita por margem, LENTO confirma em 60 s, os demais confirmam.
     */
    public DecisaoOperacao decidir(String beneficiarioId) {
        SimulacaoProperties atual = config.get();
        CenarioDeterministico cenario = CenarioDeterministico.de(beneficiarioId);
        if (cenario == CenarioDeterministico.REJ) {
            return new DecisaoOperacao(ResultadoOperacao.REJEITADA, MOTIVO_REJ, clock.instant().plusMillis(
                    sortearLatencia(atual)));
        }
        if (cenario == CenarioDeterministico.LENTO) {
            return new DecisaoOperacao(ResultadoOperacao.CONFIRMADA, null, clock.instant().plus(LATENCIA_LENTO));
        }
        long latencia = sortearLatencia(atual);
        boolean rejeita = !cenario.ativo() && random.nextDouble() < atual.taxaRejeicao();
        return rejeita
                ? new DecisaoOperacao(ResultadoOperacao.REJEITADA,
                        MOTIVOS_REJEICAO.get(random.nextInt(MOTIVOS_REJEICAO.size())),
                        clock.instant().plusMillis(latencia))
                : new DecisaoOperacao(ResultadoOperacao.CONFIRMADA, null, clock.instant().plusMillis(latencia));
    }

    private long sortearLatencia(SimulacaoProperties atual) {
        return atual.latenciaMinMs() + random.nextLong(atual.latenciaMaxMs() - atual.latenciaMinMs() + 1);
    }

    public void atualizar(SimulacaoProperties nova) {
        config.set(nova);
    }

    public void restaurarPadrao() {
        config.set(padrao);
    }
}
