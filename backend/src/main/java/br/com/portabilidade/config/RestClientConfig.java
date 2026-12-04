package br.com.portabilidade.config;

import br.com.portabilidade.adapter.out.central.CentralConveniosHttpClient;
import br.com.portabilidade.adapter.out.central.CentralErrorMapper;
import br.com.portabilidade.adapter.out.central.HmacClientInterceptor;
import br.com.portabilidade.adapter.out.central.HmacSigner;
import br.com.portabilidade.application.port.out.central.CentralConveniosPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Cliente HTTP da Central: JDK HttpClient com connect-timeout e read-timeout explícitos (06 §4), sem seguir
 * redirects (um 3xx da Central é "status não previsto"). Os métodos de fábrica são estáticos para os testes do
 * client montarem exatamente a mesma pilha sem subir o Spring.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AppProperties.class)
public class RestClientConfig {

    public static HttpClient httpClient(AppProperties.Central central) {
        return HttpClient.newBuilder()
                .connectTimeout(central.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public static JdkClientHttpRequestFactory requestFactory(AppProperties.Central central) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient(central));
        factory.setReadTimeout(central.readTimeout());
        return factory;
    }

    @Bean
    CentralConveniosPort centralConveniosPort(AppProperties props, ObjectMapper json, Clock clock) {
        return centralConveniosClient(props.central(), props.consulta().baseDelay(), json, clock);
    }

    /** Pilha completa do client da Central: timeouts, assinatura/verificação HMAC e mapeamento de erros. */
    public static CentralConveniosHttpClient centralConveniosClient(AppProperties.Central central,
                                                                    Duration baseDelayConsulta, ObjectMapper json,
                                                                    Clock clock) {
        HmacSigner signer = new HmacSigner(central.hmacSecret(), clock, central.clockSkewTolerance());
        RestClient http = RestClient.builder()
                .baseUrl(central.baseUrl().toString())
                .requestFactory(requestFactory(central))
                .requestInterceptor(new HmacClientInterceptor(signer, central.keyId(), clock))
                .build();
        return new CentralConveniosHttpClient(http, signer, new CentralErrorMapper(json), json, baseDelayConsulta);
    }
}
