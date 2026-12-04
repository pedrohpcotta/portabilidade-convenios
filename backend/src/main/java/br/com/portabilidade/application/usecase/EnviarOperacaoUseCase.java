package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.port.in.EnviarOperacao;
import br.com.portabilidade.application.port.in.ProcessamentoOperacaoException;
import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.application.port.out.central.CentralConveniosPort;
import br.com.portabilidade.application.port.out.central.CentralIntegracaoException;
import br.com.portabilidade.application.port.out.central.CentralRejeicaoException;
import br.com.portabilidade.application.port.out.central.EnvioAceito;
import br.com.portabilidade.application.port.out.central.EnvioOperacao;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.EventoOperacao;
import br.com.portabilidade.domain.operacao.FaseRejeicao;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Envio de uma operação {@code SOLICITADA} à Central (06 §2). Uma transação por operação: reivindica a linha com
 * SKIP LOCKED, chama a Central, grava estado + evento e faz commit (a transação fica aberta durante o HTTP: trade-off
 * aceito na ADR-0005). A {@code Idempotency-Key} enviada é sempre o id da operação, em toda tentativa (RNF-02).
 */
@Service
public class EnviarOperacaoUseCase implements EnviarOperacao {

    private static final System.Logger log = System.getLogger(EnviarOperacaoUseCase.class.getName());
    private static final int HTTP_UNPROCESSABLE = 422;

    private final OperacaoRepositoryPort operacoes;
    private final EventoRepositoryPort eventos;
    private final CentralConveniosPort central;
    private final TransactionOperations transacao;
    private final Clock clock;
    private final RandomGenerator random;
    private final ConfiguracaoWorkers config;

    EnviarOperacaoUseCase(OperacaoRepositoryPort operacoes, EventoRepositoryPort eventos, CentralConveniosPort central,
                          TransactionOperations transacao, Clock clock, RandomGenerator random,
                          ConfiguracaoWorkers config) {
        this.operacoes = operacoes;
        this.eventos = eventos;
        this.central = central;
        this.transacao = transacao;
        this.clock = clock;
        this.random = random;
        this.config = config;
    }

    @Override
    public Optional<UUID> processarProxima(Optional<UUID> somenteId, Set<UUID> ignorar,
                                           Consumer<UUID> aoReivindicar) {
        return transacao.execute(status -> {
            Optional<Operacao> reivindicada = operacoes.reivindicarProximaVencida(StatusOperacao.SOLICITADA, agora(),
                    somenteId, ignorar);
            if (reivindicada.isEmpty()) {
                return Optional.<UUID>empty();
            }
            Operacao op = reivindicada.get();
            aoReivindicar.accept(op.id());
            try {
                List<EventoOperacao> novos = enviar(op);
                operacoes.salvar(op);
                eventos.anexar(op.id(), novos);
            } catch (RuntimeException e) {
                throw new ProcessamentoOperacaoException(op.id(), e); // D44: rollback só desta operação
            }
            return Optional.of(op.id());
        });
    }

    /** Classificação D47. Os instantes da transição são lidos depois da resposta (o HTTP pode levar segundos). */
    private List<EventoOperacao> enviar(Operacao op) {
        DadosOperacao d = op.dados();
        try {
            EnvioAceito aceito = central.enviarOperacao(new EnvioOperacao(op.id(), d.beneficiarioId(),
                    op.parcelaIds(), d.credorCessionario(), d.contaRecebimento()));
            Instant agora = agora();
            log.log(System.Logger.Level.INFO, "Operação {0} aceita pela Central: protocolo {1} (replay={2})",
                    op.id(), aceito.protocolo(), aceito.replay());
            return op.aceitarProtocolo(aceito.protocolo(), aceito.replay(),
                    agora.plus(config.backoffConsulta().base()), agora, config.limitesConsulta());
        } catch (CentralIntegracaoException e) {
            return registrarFalha(op, e, agora());
        }
    }

    private List<EventoOperacao> registrarFalha(Operacao op, CentralIntegracaoException e, Instant agora) {
        if (e instanceof CentralRejeicaoException r && Integer.valueOf(HTTP_UNPROCESSABLE).equals(r.httpStatus())) {
            log.log(System.Logger.Level.INFO, "Operação {0} rejeitada pela Central no envio: {1}", op.id(),
                    r.codigo());
            return op.rejeitar(r.codigo(), FaseRejeicao.ENVIO, HTTP_UNPROCESSABLE, agora);
        }
        if (e.retentavel()) {
            Instant proxima = agora.plus(config.backoffEnvio().delayRespeitando(e.retryAfter().orElse(null),
                    op.dados().tentativasEnvio(), random));
            log.log(System.Logger.Level.WARNING, "Envio da operação {0} falhou ({1}); próxima tentativa em {2}",
                    op.id(), e.getMessage(), proxima);
            return op.registrarFalhaEnvio(ErrosDaCentral.paraTrilha(e), true, proxima, agora,
                    config.limitesEnvio());
        }
        log.log(System.Logger.Level.ERROR, "Envio da operação {0} falhou sem retry: {1}", op.id(), e.getMessage());
        return op.registrarFalhaEnvio(ErrosDaCentral.paraTrilha(e), false, null, agora, config.limitesEnvio());
    }

    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
