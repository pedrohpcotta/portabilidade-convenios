package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.erro.OperacaoNaoEncontradaException;
import br.com.portabilidade.application.port.in.OperacaoDetalhada;
import br.com.portabilidade.application.port.in.ReenviarOperacao;
import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.application.port.out.NotificadorOperacaoPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.domain.operacao.Operacao;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * CA-04.4 / D49 / D50: {@code FALHA_ENVIO} → {@code SOLICITADA} com as tentativas zeradas e notificação para o envio
 * imediato. A Central recebe a mesma Idempotency-Key (o id da operação). O lock pessimista espera o worker soltar a
 * linha, se ele estiver com ela.
 */
@Service
public class ReenviarOperacaoUseCase implements ReenviarOperacao {

    private final OperacaoRepositoryPort operacoes;
    private final EventoRepositoryPort eventos;
    private final NotificadorOperacaoPort notificador;
    private final TransactionOperations transacao;
    private final Clock clock;

    ReenviarOperacaoUseCase(OperacaoRepositoryPort operacoes, EventoRepositoryPort eventos,
                            NotificadorOperacaoPort notificador, TransactionOperations transacao, Clock clock) {
        this.operacoes = operacoes;
        this.eventos = eventos;
        this.notificador = notificador;
        this.transacao = transacao;
        this.clock = clock;
    }

    @Override
    public OperacaoDetalhada reenviar(UUID operacaoId) {
        transacao.executeWithoutResult(status -> {
            Operacao op = operacoes.buscarPorIdParaAtualizar(operacaoId)
                    .orElseThrow(() -> new OperacaoNaoEncontradaException(operacaoId));
            var novos = op.reenviar(clock.instant().truncatedTo(ChronoUnit.MICROS)); // 409 fora de FALHA_ENVIO
            operacoes.salvar(op);
            eventos.anexar(operacaoId, novos);
            notificador.operacaoSolicitada(operacaoId);
        });
        return new OperacaoDetalhada(operacoes.buscarPorId(operacaoId).orElseThrow(),
                eventos.listarRegistrados(operacaoId));
    }
}
