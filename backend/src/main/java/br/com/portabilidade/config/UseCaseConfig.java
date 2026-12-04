package br.com.portabilidade.config;

import br.com.portabilidade.application.usecase.ConfiguracaoAplicacao;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Liga {@code app.*} aos casos de uso sem que a aplicação conheça {@link AppProperties}. */
@Configuration(proxyBeanMethods = false)
public class UseCaseConfig {

    @Bean
    ConfiguracaoAplicacao configuracaoAplicacao(AppProperties props) {
        return new ConfiguracaoAplicacao(props.zone(), props.credorCessionario(), props.termoVersao());
    }
}
