package br.com.portabilidade.application.port.out;

import java.util.UUID;

/**
 * Avisa que uma operação foi solicitada (06 §2). Chamado dentro da transação da criação; quem quiser agir depois do
 * commit (o envio imediato da Fase 5) escuta {@link OperacaoSolicitada} com {@code AFTER_COMMIT}.
 */
public interface NotificadorOperacaoPort {

    void operacaoSolicitada(UUID operacaoId);
}
