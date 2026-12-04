package br.com.portabilidade.support;

import br.com.portabilidade.application.port.out.NotificadorOperacaoPort;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class FakeNotificador implements NotificadorOperacaoPort {

    public final List<UUID> notificadas = new ArrayList<>();

    @Override
    public void operacaoSolicitada(UUID operacaoId) {
        notificadas.add(operacaoId);
    }
}
