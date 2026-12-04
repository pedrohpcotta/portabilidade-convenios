package br.com.portabilidade.adapter.in.scheduler;

import br.com.portabilidade.application.port.in.ConsultarStatusOperacao;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Worker de consulta de status (06 §2). Agendado por {@code WorkersConfig} (D45). */
@Component
public class ConsultaStatusWorker {

    private final LoteDeOperacoes lote;

    public ConsultaStatusWorker(ConsultarStatusOperacao consultar, @Value("${app.workers.batch-size}") int batchSize) {
        this.lote = new LoteDeOperacoes("consulta", batchSize, consultar::processarProxima);
    }

    /** Lote: até {@code batch-size} operações PENDENTE vencidas, uma transação cada. Nunca lança (D44). */
    public int processarLote() {
        return lote.processar();
    }

    @Override
    public String toString() {
        return "ConsultaStatusWorker";
    }
}
