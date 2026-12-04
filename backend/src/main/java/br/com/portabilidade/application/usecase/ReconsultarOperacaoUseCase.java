package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.erro.OperacaoNaoEncontradaException;
import br.com.portabilidade.application.port.in.OperacaoDetalhada;
import br.com.portabilidade.application.port.in.ReconsultarOperacao;
import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.domain.operacao.Operacao;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * CA-04.5 / D49 / D50: {@code EXPIRADA} → {@code PENDENTE} com tentativas zeradas, prazo novo e consulta vencida
 * agora; o worker de consulta pega no próximo poll.
 */
@Service
public class ReconsultarOperacaoUseCase implements ReconsultarOperacao {

    private final OperacaoRepositoryPort operacoes;
    private final EventoRepositoryPort eventos;
    private final TransactionOperations transacao;
    private final Clock clock;
    private final ConfiguracaoWorkers config;

    ReconsultarOperacaoUseCase(OperacaoRepositoryPort operacoes, EventoRepositoryPort eventos,
                               TransactionOperations transacao, Clock clock, ConfiguracaoWorkers config) {
        this.operacoes = operacoes;
        this.eventos = eventos;
        this.transacao = transacao;
        this.clock = clock;
        this.config = config;
    }

    @Override
    public OperacaoDetalhada reconsultar(UUID operacaoId) {
        transacao.executeWithoutResult(status -> {
            Operacao op = operacoes.buscarPorIdParaAtualizar(operacaoId)
                    .orElseThrow(() -> new OperacaoNaoEncontradaException(operacaoId));
            var novos = op.reconsultar(clock.instant().truncatedTo(ChronoUnit.MICROS), config.limitesConsulta());
            operacoes.salvar(op);
            eventos.anexar(operacaoId, novos);
        });
        return new OperacaoDetalhada(operacoes.buscarPorId(operacaoId).orElseThrow(),
                eventos.listarRegistrados(operacaoId));
    }
}
