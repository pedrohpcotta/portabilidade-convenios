package br.com.centralconvenios.mock;

import br.com.centralconvenios.mock.security.HmacProperties;
import br.com.centralconvenios.mock.security.HmacSigner;
import br.com.centralconvenios.mock.simulation.SimulacaoProperties;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneId;
import java.util.Random;
import java.util.random.RandomGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties({HmacProperties.class, SimulacaoProperties.class})
public class CentralMockConfig {

    /** Datas de negócio em America/Sao_Paulo (D4); instantes sempre em UTC. */
    @Bean
    Clock clock(@Value("${central.zone}") ZoneId zona) {
        return Clock.system(zona);
    }

    /** Sorteios da simulação. {@link Random} é thread-safe; os testes injetam um dublê determinístico. */
    @Bean
    RandomGenerator randomGenerator() {
        return new Random();
    }

    @Bean
    HmacSigner hmacSigner(HmacProperties props, Clock clock) {
        return new HmacSigner(props.secret().getBytes(StandardCharsets.UTF_8), clock, props.clockSkewTolerance());
    }
}
