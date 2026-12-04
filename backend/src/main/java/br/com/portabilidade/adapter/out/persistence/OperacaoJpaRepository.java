package br.com.portabilidade.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface OperacaoJpaRepository extends JpaRepository<OperacaoEntity, UUID>,
        JpaSpecificationExecutor<OperacaoEntity> {

    Optional<OperacaoEntity> findByIdempotencyKey(String idempotencyKey);

    /** Lote dos workers (06 §2): usa o índice ix_operacao_worker (status, proxima_tentativa_em). */
    @Query(value = """
            select * from operacao
             where status = :status and proxima_tentativa_em <= :agora
             order by proxima_tentativa_em
             limit :limite
               for update skip locked
            """, nativeQuery = true)
    List<OperacaoEntity> findVencidasForUpdateSkipLocked(@Param("status") String status,
                                                         @Param("agora") Instant agora,
                                                         @Param("limite") int limite);

    /** D43: uma linha por transação; {@code ignorar} nunca vazio (o adapter usa um sentinela). */
    @Query(value = """
            select * from operacao
             where status = :status and proxima_tentativa_em <= :agora and id not in (:ignorar)
             order by proxima_tentativa_em
             limit 1
               for update skip locked
            """, nativeQuery = true)
    Optional<OperacaoEntity> reivindicarProxima(@Param("status") String status, @Param("agora") Instant agora,
                                                @Param("ignorar") Collection<UUID> ignorar);

    /** D43, envio imediato: a mesma reivindicação, só para um id. */
    @Query(value = """
            select * from operacao
             where id = :id and status = :status and proxima_tentativa_em <= :agora
               for update skip locked
            """, nativeQuery = true)
    Optional<OperacaoEntity> reivindicarPorId(@Param("id") UUID id, @Param("status") String status,
                                              @Param("agora") Instant agora);

    /** Usa o índice parcial uk_parcela_ativa (parcela_id) where ativa. */
    @Query("select p.id.parcelaId from OperacaoParcelaEntity p where p.ativa = true and p.id.parcelaId in :ids")
    Set<String> findParcelasAtivas(@Param("ids") Collection<String> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OperacaoEntity o where o.id = :id")
    Optional<OperacaoEntity> findByIdForUpdate(@Param("id") UUID id);
}
