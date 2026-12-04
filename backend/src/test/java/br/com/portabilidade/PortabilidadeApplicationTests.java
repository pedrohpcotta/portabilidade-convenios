package br.com.portabilidade;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.adapter.out.central.CentralConveniosHttpClient;
import br.com.portabilidade.application.port.out.central.CentralConveniosPort;
import java.time.Clock;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PortabilidadeApplicationTests {

    @Autowired
    private CentralConveniosPort central;

    @Autowired
    private Clock clock;

    @Test
    void deveCarregarContextoDaAplicacao() {
    }

    @Test
    void deveLigarOClientDaCentralEORelogioNaZonaDeNegocio() {
        assertThat(central).isInstanceOf(CentralConveniosHttpClient.class);
        assertThat(clock.getZone()).isEqualTo(ZoneId.of("America/Sao_Paulo"));
    }
}
