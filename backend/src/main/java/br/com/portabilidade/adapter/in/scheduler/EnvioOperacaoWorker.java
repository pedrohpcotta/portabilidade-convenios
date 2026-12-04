package br.com.portabilidade.adapter.in.scheduler;

import br.com.portabilidade.application.port.in.EnviarOperacao;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Worker de envio (06 §2). Agendado por {@code WorkersConfig} quando {@code app.workers.enabled} (D45). */
@Component
public class EnvioOperacaoWorker {

    private final LoteDeOperacoes lote;

    public EnvioOperacaoWorker(EnviarOperacao enviarOperacao, @Value("${app.workers.batch-size}") int batchSize) {
        this.lote = new LoteDeOperacoes("envio", batchSize, enviarOperacao::processarProxima);
    }

    /** Lote: até {@code batch-size} operações, uma transação cada. Nunca lança (D44). */
    public int processarLote() {
        return lote.processar();
    }

    /** Envio imediato de uma operação (listener after-commit). {@code false} se outro já a pegou ou não está vencida. */
    public boolean processarOperacao(UUID id) {
        return lote.processarUma(id);
    }

    @Override
    public String toString() {
        return "EnvioOperacaoWorker";
    }
}
