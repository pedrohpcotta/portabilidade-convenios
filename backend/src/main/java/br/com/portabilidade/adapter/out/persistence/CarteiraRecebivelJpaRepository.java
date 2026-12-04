package br.com.portabilidade.adapter.out.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface CarteiraRecebivelJpaRepository extends JpaRepository<CarteiraRecebivelEntity, UUID> {

    List<CarteiraRecebivelEntity> findByBeneficiarioIdOrderByIncluidaEmAscParcelaIdAsc(String beneficiarioId);
}
