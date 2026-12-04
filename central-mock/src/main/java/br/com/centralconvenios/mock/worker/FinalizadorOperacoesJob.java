package br.com.centralconvenios.mock.worker;

import br.com.centralconvenios.mock.store.OperacaoStore;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Finaliza a cada 500 ms as operações cujo {@code confirmarEm} já passou (04 §Processamento assíncrono). */
@Component
public class FinalizadorOperacoesJob {

    private static final Logger log = LoggerFactory.getLogger(FinalizadorOperacoesJob.class);

    private final OperacaoStore operacoes;
    private final Clock clock;

    public FinalizadorOperacoesJob(OperacaoStore operacoes, Clock clock) {
        this.operacoes = operacoes;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 500)
    public void finalizarVencidas() {
        int finalizadas = operacoes.finalizarVencidas(clock.instant());
        if (finalizadas > 0) {
            log.info("Operações finalizadas: {}", finalizadas);
        }
    }
}
