package br.com.portabilidade.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;

/** T3.1 — JDK HttpClient com connect-timeout e factory com read-timeout (06 §4). */
class RestClientConfigTest {

    private static final AppProperties.Central CENTRAL = new AppProperties.Central(URI.create("http://localhost:8081"),
            "plataforma-portabilidade", "segredo", Duration.ofSeconds(2), Duration.ofSeconds(3),
            Duration.ofSeconds(300));

    @Test
    void httpClientDeveTerConnectTimeoutDaConfiguracao() {
        HttpClient client = RestClientConfig.httpClient(CENTRAL);

        assertThat(client.connectTimeout()).contains(Duration.ofSeconds(2));
        assertThat(client.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
    }

    @Test
    void factoryDeveTerReadTimeoutDaConfiguracao() {
        JdkClientHttpRequestFactory factory = RestClientConfig.requestFactory(CENTRAL);

        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(Duration.ofSeconds(3));
    }
}
