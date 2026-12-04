package br.com.portabilidade.config;

import java.net.http.HttpClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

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
}
