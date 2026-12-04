package br.com.portabilidade.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface OperacaoJpaRepository extends JpaRepository<OperacaoEntity, UUID> {

    Optional<OperacaoEntity> findByIdempotencyKey(String idempotencyKey);
}
