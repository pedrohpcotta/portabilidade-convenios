package br.com.portabilidade.adapter.in.scheduler;

import br.com.portabilidade.application.port.out.OperacaoSolicitada;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envio imediato depois do commit da criação ou do reenvio (06 §2, D45, D49), pelo mesmo método do worker. Se o
 * scheduler já travou a linha, o SKIP LOCKED devolve vazio e nada acontece.
 */
@Component
@ConditionalOnProperty(name = "app.workers.enabled", havingValue = "true")
class EnvioImediatoListener {

    private final EnvioOperacaoWorker worker;

    EnvioImediatoListener(EnvioOperacaoWorker worker) {
        this.worker = worker;
    }

    @Async(WorkersAsync.EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void aoSolicitar(OperacaoSolicitada evento) {
        worker.processarOperacao(evento.operacaoId());
    }
}
