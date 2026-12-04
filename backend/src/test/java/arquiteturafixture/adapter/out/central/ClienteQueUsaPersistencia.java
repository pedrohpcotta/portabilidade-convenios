package arquiteturafixture.adapter.out.central;

import arquiteturafixture.adapter.out.persistence.RepositorioFixture;

/** FIXTURE de violação: um adapter de saída dependendo de outro. */
public class ClienteQueUsaPersistencia {

    private RepositorioFixture repositorio;
}
