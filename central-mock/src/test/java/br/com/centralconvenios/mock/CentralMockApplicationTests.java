package br.com.centralconvenios.mock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class CentralMockApplicationTests {

    @Test
    void deveCarregarContextoDaAplicacao() {
    }
}
