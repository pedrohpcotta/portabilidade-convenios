package br.com.centralconvenios.mock.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/** Dublês da simulação: sorteio controlado, pausas registradas e relógio controlável. */
@TestConfiguration(proxyBeanMethods = false)
@Import(MutableClockConfig.class)
public class SimulacaoTesteConfig {

    @Bean
    @Primary
    RandomFixo randomFixo() {
        return new RandomFixo();
    }

    @Bean
    @Primary
    PausadorDeTeste pausadorDeTeste() {
        return new PausadorDeTeste();
    }
}
