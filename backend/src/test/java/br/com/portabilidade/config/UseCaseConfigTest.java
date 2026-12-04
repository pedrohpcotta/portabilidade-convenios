package br.com.portabilidade.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Random;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/**
 * T8.1 — {@code RandomGenerator.getDefault()} (L32X64MixRandom) fica no módulo {@code jdk.random} até o JDK 22, e a
 * JRE 21 da imagem Docker não o tem: o contexto caía no contêiner (o JDK 25 local já o traz em {@code java.base}, por
 * isso os testes não pegavam). {@link Random} está em {@code java.base} em qualquer JDK 21+ e é thread-safe, o que
 * importa porque o bean é compartilhado pelos workers de envio e de consulta.
 */
class UseCaseConfigTest {

    @Test
    void geradorDoJitterEUmRandomDoJavaBaseSeguroEntreThreads() {
        RandomGenerator gerador = new UseCaseConfig().randomGenerator();

        assertThat(gerador).isInstanceOf(Random.class);
        assertThat(gerador.getClass().getModule().getName()).isEqualTo("java.base");
    }
}
