package arquiteturafixture.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

/** FIXTURE: repositório Spring Data. */
public interface RepositorioFixture extends JpaRepository<Object, Long> {
}
