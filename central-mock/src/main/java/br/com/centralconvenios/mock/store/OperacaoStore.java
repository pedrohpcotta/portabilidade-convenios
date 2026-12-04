package br.com.centralconvenios.mock.store;

import br.com.centralconvenios.mock.api.CentralException;
import br.com.centralconvenios.mock.simulation.DecisaoOperacao;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Operações e idempotência em memória. Aceite e finalização rodam sob um lock único: a checagem de ABERTA,
 * a reserva das parcelas e o registro da chave acontecem de forma atômica.
 */
@Component
public class OperacaoStore {

    public record RegistroIdempotencia(String requestHash, String protocolo) {
    }

    public record NovaOperacao(String idempotencyKey, String requestHash, String beneficiarioId, List<String> parcelas,
                               String credorCessionario, ContaRecebimento contaRecebimento) {
    }

    public record Aceite(String protocolo, boolean replay) {
    }

    private final Object lock = new Object();
    private final Map<String, OperacaoMock> porProtocolo = new ConcurrentHashMap<>();
    private final Map<String, RegistroIdempotencia> porChave = new ConcurrentHashMap<>();
    private final Map<String, Integer> consultasPorProtocolo = new ConcurrentHashMap<>();
    private final AgendaStore agendas;
    private final Clock clock;

    public OperacaoStore(AgendaStore agendas, Clock clock) {
        this.agendas = agendas;
        this.clock = clock;
    }

    public Optional<RegistroIdempotencia> buscarPorChave(String idempotencyKey) {
        return Optional.ofNullable(porChave.get(idempotencyKey));
    }

    public Optional<OperacaoMock> buscarPorProtocolo(String protocolo) {
        return Optional.ofNullable(porProtocolo.get(protocolo));
    }

    /**
     * Aceita a operação: reserva as parcelas (→ EM_PORTABILIDADE) e registra a chave. Refaz a checagem de
     * idempotência dentro do lock, para resolver a corrida de duas requisições com a mesma chave.
     */
    public Aceite aceitar(NovaOperacao nova, Supplier<DecisaoOperacao> decisao) {
        synchronized (lock) {
            RegistroIdempotencia existente = porChave.get(nova.idempotencyKey());
            if (existente != null) {
                if (!existente.requestHash().equals(nova.requestHash())) {
                    throw chaveReutilizada();
                }
                return new Aceite(existente.protocolo(), true);
            }

            List<ParcelaMock> reservadas = nova.parcelas().stream()
                    .map(id -> agendas.buscar(id)
                            .filter(p -> p.beneficiarioId().equals(nova.beneficiarioId()))
                            .filter(p -> p.status() == StatusParcela.ABERTA)
                            .orElseThrow(() -> new CentralException(HttpStatus.UNPROCESSABLE_ENTITY,
                                    "PARCELA_INDISPONIVEL", "Parcela indisponível para portabilidade: " + id)))
                    .toList();
            reservadas.forEach(p -> agendas.atualizar(p.comStatus(StatusParcela.EM_PORTABILIDADE, p.credorAtual())));

            String protocolo = "PROT-" + UUID.randomUUID();
            porProtocolo.put(protocolo, new OperacaoMock(protocolo, nova.idempotencyKey(), nova.requestHash(),
                    nova.beneficiarioId(), List.copyOf(nova.parcelas()), nova.credorCessionario(),
                    nova.contaRecebimento(), OperacaoMock.Status.PENDENTE, clock.instant(), decisao.get()));
            porChave.put(nova.idempotencyKey(), new RegistroIdempotencia(nova.requestHash(), protocolo));
            return new Aceite(protocolo, false);
        }
    }

    /**
     * Aplica a decisão das operações vencidas (04 §Processamento assíncrono): CONFIRMADA → parcelas PORTADA com o
     * cessionário como credor; REJEITADA → parcelas voltam a ABERTA. Devolve quantas foram finalizadas.
     */
    public int finalizarVencidas(Instant agora) {
        synchronized (lock) {
            List<OperacaoMock> vencidas = porProtocolo.values().stream()
                    .filter(OperacaoMock::pendente)
                    .filter(op -> !op.decisao().confirmarEm().isAfter(agora))
                    .toList();
            vencidas.forEach(this::finalizar);
            return vencidas.size();
        }
    }

    private void finalizar(OperacaoMock pendente) {
        OperacaoMock finalizada = pendente.finalizada();
        boolean confirmada = finalizada.status() == OperacaoMock.Status.CONFIRMADA;
        for (String parcelaId : finalizada.parcelas()) {
            agendas.buscar(parcelaId).ifPresent(p -> agendas.atualizar(confirmada
                    ? p.comStatus(StatusParcela.PORTADA, finalizada.credorCessionario())
                    : p.comStatus(StatusParcela.ABERTA, p.credorAtual())));
        }
        porProtocolo.put(finalizada.protocolo(), finalizada);
    }

    /** Conta as consultas de status de um protocolo (cenário INVALIDA, D12). Devolve o total após esta. */
    public int registrarConsulta(String protocolo) {
        return consultasPorProtocolo.merge(protocolo, 1, Integer::sum);
    }

    public void limpar() {
        synchronized (lock) {
            porProtocolo.clear();
            porChave.clear();
            consultasPorProtocolo.clear();
        }
    }

    public static CentralException chaveReutilizada() {
        return new CentralException(HttpStatus.UNPROCESSABLE_ENTITY, "IDEMPOTENCY_KEY_REUTILIZADA",
                "Idempotency-Key já usada com outro conteúdo.");
    }
}
