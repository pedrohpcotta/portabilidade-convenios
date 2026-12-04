package br.com.portabilidade.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface AutorizacaoJpaRepository extends JpaRepository<AutorizacaoEntity, UUID> {

    Optional<AutorizacaoEntity> findByBeneficiarioIdAndConvenioId(String beneficiarioId, String convenioId);

    List<AutorizacaoEntity> findByBeneficiarioId(String beneficiarioId);
}
