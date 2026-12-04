package arquiteturafixture.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** FIXTURE de violação: anotação JPA no domínio. O ArchitectureTest exige que A-01 acuse isto. */
@Entity
public class EntidadeVazada {

    @Id
    private Long id;
}
