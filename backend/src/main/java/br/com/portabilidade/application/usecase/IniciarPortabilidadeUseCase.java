package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.erro.IdempotencyKeyReutilizadaException;
import br.com.portabilidade.application.erro.ParcelaEmOutraOperacaoException;
import br.com.portabilidade.application.erro.ParcelaInelegivelException;
import br.com.portabilidade.application.erro.ParcelasInvalidasException;
import br.com.portabilidade.application.port.in.IniciarPortabilidade;
import br.com.portabilidade.application.port.in.OperacaoDetalhada;
import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.application.port.out.NotificadorOperacaoPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.application.port.out.UnicidadeVioladaException;
import br.com.portabilidade.application.port.out.central.ParcelaCentral;
import br.com.portabilidade.application.usecase.AvaliacaoAgenda.ParcelaAvaliada;
import br.com.portabilidade.domain.agenda.MotivoInelegibilidade;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.OperacaoCriada;
import br.com.portabilidade.domain.operacao.ParcelaOperacao;
import br.com.portabilidade.domain.operacao.RequestHash;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * RF-03 / RNF-02 (06 §1). Não chama o envio da Central: persiste SOLICITADA e notifica (o envio é da Fase 5).
 *
 * <p>O método não é transacional: a agenda é lida na Central sem transação aberta e cada passo de escrita roda numa
 * transação própria ({@link TransactionOperations}). A unicidade é garantida pelo banco: quem perde a corrida recebe
 * {@link UnicidadeVioladaException} já com a transação desfeita e trata numa transação NOVA.
 *
 * <p>Ordem das validações (D33): chave → parcelas vazias/duplicadas → replay/reuso da chave → autorização local →
 * agenda na Central → reservada localmente (409) → inelegível ou fora da agenda (422) → INSERT.
 */
@Service
public class IniciarPortabilidadeUseCase implements IniciarPortabilidade {

    private static final System.Logger log = System.getLogger(IniciarPortabilidadeUseCase.class.getName());

    private final OperacaoRepositoryPort operacoes;
    private final EventoRepositoryPort eventos;
    private final NotificadorOperacaoPort notificador;
    private final AvaliacaoAgenda avaliacao;
    private final TransactionOperations transacao;
    private final Clock clock;
    private final String credorCessionario;

    IniciarPortabilidadeUseCase(OperacaoRepositoryPort operacoes, EventoRepositoryPort eventos,
                                NotificadorOperacaoPort notificador, AvaliacaoAgenda avaliacao,
                                TransactionOperations transacao, Clock clock, ConfiguracaoAplicacao config) {
        this.operacoes = operacoes;
        this.eventos = eventos;
        this.notificador = notificador;
        this.avaliacao = avaliacao;
        this.transacao = transacao;
        this.clock = clock;
        this.credorCessionario = config.credorCessionario();
    }

    @Override
    public ResultadoSolicitacao solicitar(SolicitacaoPortabilidade s) {
        String chave = IniciarPortabilidade.normalizarChave(s.idempotencyKey());
        List<String> parcelaIds = validarLista(s.parcelas());
        String hash = RequestHash.calcular(s.beneficiarioId(), parcelaIds, s.contaRecebimento());

        if (operacoes.buscarPorIdempotencyKey(chave).isPresent()) {
            return replay(chave, hash);
        }

        AvaliacaoAgenda.Avaliacao agenda = avaliacao.avaliar(s.beneficiarioId());
        List<ParcelaOperacao> snapshot;
        try {
            snapshot = validarElegibilidade(parcelaIds, agenda);
        } catch (ParcelaEmOutraOperacaoException e) {
            // Corrida da I-03: o vencedor com esta mesma chave pode ter feito commit depois da checagem acima, e as
            // parcelas aparecem reservadas por ele. A chave manda (D33): se a operação dela existe agora, é replay.
            if (operacoes.buscarPorIdempotencyKey(chave).isPresent()) {
                log.log(System.Logger.Level.INFO, "Corrida na Idempotency-Key {0}: parcelas reservadas pelo vencedor",
                        chave);
                return replay(chave, hash);
            }
            throw e;
        }

        UUID id = UUID.randomUUID();
        try {
            transacao.executeWithoutResult(status -> {
                OperacaoCriada criada = Operacao.solicitar(id, chave, hash, s.beneficiarioId(), snapshot,
                        credorCessionario, s.contaRecebimento(), agora());
                operacoes.salvar(criada.operacao());
                eventos.anexar(id, criada.eventos());
                notificador.operacaoSolicitada(id);
            });
        } catch (UnicidadeVioladaException e) {
            return switch (e.restricao()) {
                case IDEMPOTENCY_KEY -> {
                    log.log(System.Logger.Level.INFO, "Corrida na Idempotency-Key {0}: relendo o vencedor", chave);
                    yield replay(chave, hash);
                }
                case PARCELA_ATIVA -> throw new ParcelaEmOutraOperacaoException(
                        operacoes.parcelasReservadas(parcelaIds).stream().sorted().toList());
                case AUTORIZACAO -> throw e;
            };
        }
        log.log(System.Logger.Level.INFO, "Operação {0} solicitada: {1} parcela(s), conta {2}", id,
                snapshot.size(), s.contaRecebimento());
        return new ResultadoSolicitacao(detalhar(id), false);
    }

    /**
     * Regra do replay numa transação NOVA (a da criação, se houve, já fez rollback): relê pela chave; hash igual →
     * grava {@code REQUISICAO_DUPLICADA_IGNORADA} nesta mesma transação; hash diferente → 422.
     */
    private ResultadoSolicitacao replay(String chave, String hash) {
        UUID id = transacao.execute(status -> {
            Operacao existente = operacoes.buscarPorIdempotencyKey(chave).orElseThrow(() ->
                    new IllegalStateException("Idempotency-Key " + chave + " violada, mas o registro não foi achado"));
            if (!existente.dados().requestHash().equals(hash)) {
                throw new IdempotencyKeyReutilizadaException(chave);
            }
            eventos.anexar(existente.id(), existente.registrarRequisicaoDuplicada(chave, agora()));
            return existente.id();
        });
        log.log(System.Logger.Level.INFO, "Requisição duplicada ignorada para a operação {0}", id);
        return new ResultadoSolicitacao(detalhar(id), true);
    }

    private static List<String> validarLista(List<String> parcelas) {
        if (parcelas == null || parcelas.isEmpty()) {
            throw new ParcelasInvalidasException(ParcelasInvalidasException.Problema.VAZIAS);
        }
        if (new HashSet<>(parcelas).size() != parcelas.size()) {
            throw new ParcelasInvalidasException(ParcelasInvalidasException.Problema.DUPLICADA);
        }
        return List.copyOf(parcelas);
    }

    /** 409 para as reservadas localmente (prioridade D3); depois 422 para a primeira inelegível ou ausente. */
    private static List<ParcelaOperacao> validarElegibilidade(List<String> parcelaIds,
                                                              AvaliacaoAgenda.Avaliacao agenda) {
        Map<String, ParcelaAvaliada> porId = agenda.parcelas().stream()
                .collect(Collectors.toMap(a -> a.parcela().parcelaId(), Function.identity(), (a, b) -> a));
        List<String> reservadas = parcelaIds.stream()
                .filter(id -> porId.containsKey(id)
                        && porId.get(id).motivo().filter(MotivoInelegibilidade.EM_OPERACAO_LOCAL::equals).isPresent())
                .sorted()
                .toList();
        if (!reservadas.isEmpty()) {
            throw new ParcelaEmOutraOperacaoException(reservadas);
        }
        for (String id : parcelaIds) {
            ParcelaAvaliada avaliada = porId.get(id);
            if (avaliada == null) {
                throw new ParcelaInelegivelException(id, ParcelaInelegivelException.NAO_ENCONTRADA_NA_AGENDA);
            }
            if (!avaliada.elegivel()) {
                throw new ParcelaInelegivelException(id, avaliada.motivo().orElseThrow().name());
            }
        }
        return parcelaIds.stream().map(id -> {
            ParcelaCentral p = porId.get(id).parcela();
            return new ParcelaOperacao(p.parcelaId(), p.convenioId(), p.valor(), p.dataDesconto());
        }).toList();
    }

    private OperacaoDetalhada detalhar(UUID id) {
        Operacao operacao = operacoes.buscarPorId(id).orElseThrow();
        return new OperacaoDetalhada(operacao, eventos.listarRegistrados(id));
    }

    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
