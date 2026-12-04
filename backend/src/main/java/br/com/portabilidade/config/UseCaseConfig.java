package br.com.portabilidade.config;

import br.com.portabilidade.application.usecase.ConfiguracaoAplicacao;
import br.com.portabilidade.application.usecase.ConfiguracaoWorkers;
import br.com.portabilidade.domain.operacao.LimitesConsulta;
import br.com.portabilidade.domain.operacao.LimitesEnvio;
import br.com.portabilidade.domain.shared.BackoffPolicy;
import java.util.Random;
import java.util.random.RandomGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Liga {@code app.*} aos casos de uso sem que a aplicação conheça {@link AppProperties}. */
@Configuration(proxyBeanMethods = false)
public class UseCaseConfig {

    @Bean
    ConfiguracaoAplicacao configuracaoAplicacao(AppProperties props) {
        return new ConfiguracaoAplicacao(props.zone(), props.credorCessionario(), props.termoVersao());
    }

    @Bean
    ConfiguracaoWorkers configuracaoWorkers(AppProperties props) {
        AppProperties.Envio envio = props.envio();
        AppProperties.Consulta consulta = props.consulta();
        return new ConfiguracaoWorkers(new LimitesEnvio(envio.maxTentativas()),
                new BackoffPolicy(envio.baseDelay(), envio.maxDelay()),
                new LimitesConsulta(consulta.maxTentativas(), consulta.prazoMaximo()),
                new BackoffPolicy(consulta.baseDelay(), consulta.maxDelay()));
    }

    /**
     * Jitter do backoff (06 §3). Testes trocam por um determinístico quando precisam. {@link Random}: está em
     * {@code java.base} em qualquer JRE 21 (o padrão do {@code RandomGenerator} exige {@code jdk.random}, ausente na
     * imagem Docker) e é thread-safe (compartilhado pelos dois workers).
     */
    @Bean
    RandomGenerator randomGenerator() {
        return new Random();
    }
}
