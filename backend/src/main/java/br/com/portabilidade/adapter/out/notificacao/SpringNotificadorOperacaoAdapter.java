package br.com.portabilidade.adapter.out.notificacao;

import br.com.portabilidade.application.port.out.NotificadorOperacaoPort;
import br.com.portabilidade.application.port.out.OperacaoSolicitada;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Publica {@link OperacaoSolicitada} no {@link ApplicationEventPublisher} (06 §2). Nesta fase não há listener: o
 * envio à Central entra na Fase 5, com um {@code @TransactionalEventListener(AFTER_COMMIT)} em adapter.in.scheduler.
 */
@Component
class SpringNotificadorOperacaoAdapter implements NotificadorOperacaoPort {

    private final ApplicationEventPublisher publisher;

    SpringNotificadorOperacaoAdapter(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void operacaoSolicitada(UUID operacaoId) {
        publisher.publishEvent(new OperacaoSolicitada(operacaoId));
    }
}
