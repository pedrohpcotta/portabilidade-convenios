package br.com.portabilidade;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PortabilidadeApplicationTests {

    @Test
    void deveCarregarContextoDaAplicacao() {
    }
}
