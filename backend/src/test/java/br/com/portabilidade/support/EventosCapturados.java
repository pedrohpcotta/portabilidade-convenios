package br.com.portabilidade.support;

import br.com.portabilidade.application.port.out.OperacaoSolicitada;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Captura os {@link OperacaoSolicitada} publicados pelo adapter de notificação, depois do commit (o mesmo momento em
 * que o listener do envio vai agir na Fase 5). Thread-safe: as requisições rodam em threads do servidor.
 */
@TestConfiguration(proxyBeanMethods = false)
public class EventosCapturados {

    private final List<OperacaoSolicitada> eventos = new CopyOnWriteArrayList<>();

    @TransactionalEventListener
    void capturar(OperacaoSolicitada evento) {
        eventos.add(evento);
    }

    public List<OperacaoSolicitada> eventos() {
        return List.copyOf(eventos);
    }

    public void limpar() {
        eventos.clear();
    }
}
