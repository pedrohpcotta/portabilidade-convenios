package br.com.portabilidade.application.port.out;

import br.com.portabilidade.application.port.in.FiltroOperacoes;
import br.com.portabilidade.application.port.in.Pagina;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Persistência do agregado. {@code salvar} devolve o agregado com a versão nova (lock otimista). */
public interface OperacaoRepositoryPort {

    Operacao salvar(Operacao operacao);

    Optional<Operacao> buscarPorId(UUID id);

    Optional<Operacao> buscarPorIdempotencyKey(String idempotencyKey);

    /**
     * Lote dos workers: operações no {@code status} com {@code proximaTentativaEm <= agora}, mais antigas primeiro,
     * travadas com {@code FOR UPDATE SKIP LOCKED} até o fim da transação corrente (obrigatória).
     * Linhas travadas por outra transação são puladas, nunca esperadas (06 §2).
     */
    List<Operacao> buscarVencidasParaProcessar(StatusOperacao status, Instant agora, int limite);

    /**
     * Workers (D43): trava com {@code FOR UPDATE SKIP LOCKED} a operação mais antiga no {@code status} com
     * {@code proximaTentativaEm <= agora} (só {@code somenteId}, se informado; nenhuma de {@code ignorar}). Linha
     * travada por outra transação é pulada. Exige transação.
     */
    Optional<Operacao> reivindicarProximaVencida(StatusOperacao status, Instant agora, Optional<UUID> somenteId,
                                                 Set<UUID> ignorar);

    /** Painel (RF-08): filtro opcional, ordenado por {@code criadaEm} desc e {@code id} desc (D38). */
    Pagina<Operacao> listar(FiltroOperacoes filtro, int pagina, int tamanho);

    /** Dentre {@code parcelaIds}, as reservadas por alguma operação ativa (status != REJEITADA, CA-02.3). */
    Set<String> parcelasReservadas(Collection<String> parcelaIds);

    /** Carrega com lock pessimista ({@code FOR UPDATE}) até o fim da transação corrente (obrigatória). */
    Optional<Operacao> buscarPorIdParaAtualizar(UUID id);
}
