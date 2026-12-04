package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.port.in.ConsultarStatusOperacao;
import br.com.portabilidade.application.port.in.ProcessamentoOperacaoException;
import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.application.port.out.central.CentralConveniosPort;
import br.com.portabilidade.application.port.out.central.CentralIntegracaoException;
import br.com.portabilidade.application.port.out.central.StatusCentral;
import br.com.portabilidade.domain.operacao.EventoOperacao;
import br.com.portabilidade.domain.operacao.FaseRejeicao;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Consulta de status de uma operação {@code PENDENTE} (06 §2), uma transação por operação, como no envio:
 * <ul>
 *   <li>204 → próxima consulta em {@code max(Retry-After, backoff)}, sem evento (o agregado expira se estourar);</li>
 *   <li>CONFIRMADA → {@code confirmar()} e, na MESMA transação, carteira + {@code concluir()};</li>
 *   <li>REJEITADA → {@code rejeitar(fase=CONSULTA)}, que libera as parcelas;</li>
 *   <li>falha da Central, retentável ou não (D48) → {@code CONSULTA_FALHOU} com backoff.</li>
 * </ul>
 */
@Service
public class ConsultarStatusOperacaoUseCase implements ConsultarStatusOperacao {

    private static final System.Logger log = System.getLogger(ConsultarStatusOperacaoUseCase.class.getName());
    private static final int HTTP_OK = 200;

    private final OperacaoRepositoryPort operacoes;
    private final EventoRepositoryPort eventos;
    private final CentralConveniosPort central;
    private final ConcluirOperacaoUseCase concluir;
    private final TransactionOperations transacao;
    private final Clock clock;
    private final RandomGenerator random;
    private final ConfiguracaoWorkers config;

    ConsultarStatusOperacaoUseCase(OperacaoRepositoryPort operacoes, EventoRepositoryPort eventos,
                                   CentralConveniosPort central, ConcluirOperacaoUseCase concluir,
                                   TransactionOperations transacao, Clock clock, RandomGenerator random,
                                   ConfiguracaoWorkers config) {
        this.operacoes = operacoes;
        this.eventos = eventos;
        this.central = central;
        this.concluir = concluir;
        this.transacao = transacao;
        this.clock = clock;
        this.random = random;
        this.config = config;
    }

    @Override
    public Optional<UUID> processarProxima(Optional<UUID> somenteId, Set<UUID> ignorar,
                                           Consumer<UUID> aoReivindicar) {
        return transacao.execute(status -> {
            Optional<Operacao> reivindicada = operacoes.reivindicarProximaVencida(StatusOperacao.PENDENTE, agora(),
                    somenteId, ignorar);
            if (reivindicada.isEmpty()) {
                return Optional.<UUID>empty();
            }
            Operacao op = reivindicada.get();
            aoReivindicar.accept(op.id());
            try {
                List<EventoOperacao> novos = consultar(op);
                operacoes.salvar(op);
                eventos.anexar(op.id(), novos);
            } catch (RuntimeException e) {
                throw new ProcessamentoOperacaoException(op.id(), e); // D44: inclusive a carteira fora do ar
            }
            return Optional.of(op.id());
        });
    }

    private List<EventoOperacao> consultar(Operacao op) {
        StatusCentral resposta;
        try {
            resposta = central.consultarStatus(op.dados().protocolo());
        } catch (CentralIntegracaoException e) {
            return registrarFalha(op, e, agora());
        }
        Instant agora = agora();
        return switch (resposta) {
            case StatusCentral.Pendente p -> {
                Instant proxima = agora.plus(config.backoffConsulta().delayRespeitando(p.retryAfter(),
                        op.dados().tentativasConsulta(), random));
                yield op.registrarConsultaPendente(proxima, agora, config.limitesConsulta());
            }
            case StatusCentral.Confirmada c -> {
                List<EventoOperacao> novos = new ArrayList<>(op.confirmar(agora));
                novos.addAll(concluir.concluir(op, agora));
                log.log(System.Logger.Level.INFO, "Operação {0} confirmada e concluída", op.id());
                yield novos;
            }
            case StatusCentral.Rejeitada r -> {
                log.log(System.Logger.Level.INFO, "Operação {0} rejeitada pela Central: {1}", op.id(), r.motivo());
                yield op.rejeitar(r.motivo(), FaseRejeicao.CONSULTA, HTTP_OK, agora);
            }
        };
    }

    private List<EventoOperacao> registrarFalha(Operacao op, CentralIntegracaoException e, Instant agora) {
        Instant proxima = agora.plus(config.backoffConsulta().delayRespeitando(e.retryAfter().orElse(null),
                op.dados().tentativasConsulta(), random));
        log.log(e.retentavel() ? System.Logger.Level.WARNING : System.Logger.Level.ERROR,
                "Consulta da operação {0} falhou ({1}); próxima em {2}", op.id(), e.getMessage(), proxima);
        return op.registrarFalhaConsulta(ErrosDaCentral.paraTrilha(e), proxima, agora, config.limitesConsulta());
    }

    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
