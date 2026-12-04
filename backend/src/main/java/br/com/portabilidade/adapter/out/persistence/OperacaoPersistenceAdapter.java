package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.application.port.in.FiltroOperacoes;
import br.com.portabilidade.application.port.in.Pagina;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter do agregado. Atualiza a entidade gerenciada (não faz merge de instância nova): compara a versão do
 * domínio com a do banco (versão velha → conflito) e o {@code @Version} cobre a corrida entre transações (D21).
 * Violação de {@code uk_operacao_idempotency_key} ou {@code uk_parcela_ativa} sai como
 * {@code UnicidadeVioladaException} (D30); a transação corrente fica perdida.
 */
@Component
class OperacaoPersistenceAdapter implements OperacaoRepositoryPort {

    private final OperacaoJpaRepository repository;

    OperacaoPersistenceAdapter(OperacaoJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public Operacao salvar(Operacao operacao) {
        DadosOperacao d = operacao.dados();
        OperacaoEntity entity = repository.findById(d.id())
                .map(existente -> {
                    if (!Objects.equals(existente.version, d.version())) {
                        throw new ObjectOptimisticLockingFailureException(OperacaoEntity.class, d.id());
                    }
                    OperacaoMapper.atualizar(existente, d);
                    return existente;
                })
                .orElseGet(() -> OperacaoMapper.nova(d));
        try {
            return OperacaoMapper.paraDominio(repository.saveAndFlush(entity));
        } catch (DataIntegrityViolationException violacao) {
            throw ViolacaoDeUnicidade.traduzir(violacao).orElseThrow(() -> violacao);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Operacao> buscarPorId(UUID id) {
        return repository.findById(id).map(OperacaoMapper::paraDominio);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Operacao> buscarPorIdempotencyKey(String idempotencyKey) {
        return repository.findByIdempotencyKey(idempotencyKey).map(OperacaoMapper::paraDominio);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Operacao> buscarVencidasParaProcessar(StatusOperacao status, Instant agora, int limite) {
        return repository.findVencidasForUpdateSkipLocked(status.name(), agora, limite).stream()
                .map(OperacaoMapper::paraDominio).toList();
    }

    /** UUID que nunca é id de operação: o {@code not in} do Postgres não aceita lista vazia. */
    private static final UUID SENTINELA = new UUID(0L, 0L);

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Operacao> reivindicarProximaVencida(StatusOperacao status, Instant agora,
                                                        Optional<UUID> somenteId, Set<UUID> ignorar) {
        Optional<OperacaoEntity> entity;
        if (somenteId.isPresent()) {
            entity = ignorar.contains(somenteId.get()) ? Optional.empty()
                    : repository.reivindicarPorId(somenteId.get(), status.name(), agora);
        } else {
            entity = repository.reivindicarProxima(status.name(), agora,
                    ignorar.isEmpty() ? List.of(SENTINELA) : ignorar);
        }
        return entity.map(OperacaoMapper::paraDominio);
    }

    @Override
    @Transactional(readOnly = true)
    public Pagina<Operacao> listar(FiltroOperacoes filtro, int pagina, int tamanho) {
        Specification<OperacaoEntity> spec = (raiz, consulta, cb) -> cb.conjunction();
        if (filtro.beneficiarioId() != null) {
            spec = spec.and((raiz, consulta, cb) -> cb.equal(raiz.get("beneficiarioId"), filtro.beneficiarioId()));
        }
        if (!filtro.status().isEmpty()) {
            spec = spec.and((raiz, consulta, cb) -> raiz.get("status").in(filtro.status()));
        }
        Page<OperacaoEntity> page = repository.findAll(spec, PageRequest.of(pagina, tamanho,
                Sort.by(Sort.Order.desc("criadaEm"), Sort.Order.desc("id"))));
        return new Pagina<>(page.getContent().stream().map(OperacaoMapper::paraDominio).toList(), pagina, tamanho,
                page.getTotalElements(), page.getTotalPages());
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> parcelasReservadas(Collection<String> parcelaIds) {
        return parcelaIds.isEmpty() ? Set.of() : Set.copyOf(repository.findParcelasAtivas(parcelaIds));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Operacao> buscarPorIdParaAtualizar(UUID id) {
        return repository.findByIdForUpdate(id).map(OperacaoMapper::paraDominio);
    }
}
