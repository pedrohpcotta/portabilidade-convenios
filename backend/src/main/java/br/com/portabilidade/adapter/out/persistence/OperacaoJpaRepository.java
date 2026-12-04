package br.com.portabilidade.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface OperacaoJpaRepository extends JpaRepository<OperacaoEntity, UUID> {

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

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OperacaoEntity o where o.id = :id")
    Optional<OperacaoEntity> findByIdForUpdate(@Param("id") UUID id);
}
