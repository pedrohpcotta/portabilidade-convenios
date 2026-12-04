package br.com.portabilidade.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Relógio único da aplicação, na zona das datas de negócio (02 §Configuração). Testes trocam por um fixo. */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    Clock clock(AppProperties props) {
        return Clock.system(props.zone());
    }
}
