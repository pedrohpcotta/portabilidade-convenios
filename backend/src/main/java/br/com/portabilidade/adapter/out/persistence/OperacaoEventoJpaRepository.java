package br.com.portabilidade.adapter.out.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface OperacaoEventoJpaRepository extends JpaRepository<OperacaoEventoEntity, Long> {

    List<OperacaoEventoEntity> findByOperacaoIdOrderByIdAsc(UUID operacaoId);
}
