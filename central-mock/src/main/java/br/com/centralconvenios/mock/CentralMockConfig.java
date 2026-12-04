package br.com.centralconvenios.mock;

import br.com.centralconvenios.mock.security.HmacProperties;
import br.com.centralconvenios.mock.security.HmacSigner;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(HmacProperties.class)
public class CentralMockConfig {

    /** Datas de negócio em America/Sao_Paulo (D4); instantes sempre em UTC. */
    @Bean
    Clock clock(@Value("${central.zone}") ZoneId zona) {
        return Clock.system(zona);
    }

    @Bean
    HmacSigner hmacSigner(HmacProperties props, Clock clock) {
        return new HmacSigner(props.secret().getBytes(StandardCharsets.UTF_8), clock, props.clockSkewTolerance());
    }
}
