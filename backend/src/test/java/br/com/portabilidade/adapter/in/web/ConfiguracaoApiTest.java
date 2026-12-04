package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;

/** T8.0 / D68 — o frontend obtém do backend o credor cessionário e a versão do termo (uma só fonte de configuração). */
class ConfiguracaoApiTest extends ApiTestBase {

    @Value("${app.credor-cessionario}")
    private String credorConfigurado;

    @Value("${app.termo-versao}")
    private String termoConfigurado;

    @Test
    void deveDevolverOCredorCessionarioEAVersaoDoTermoConfigurados() {
        Resposta r = get("/api/v1/configuracao");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.corpo().get("credorCessionario").asText()).isEqualTo(credorConfigurado).isNotBlank();
        assertThat(r.corpo().get("termoVersao").asText()).isEqualTo(termoConfigurado).isNotBlank();
        assertThat(r.headers().getFirst("X-Correlation-Id")).isNotBlank();
    }

    @Test
    void frontendDoDockerPodeLerAConfiguracao() {
        Resposta r = chamar(HttpMethod.GET, "/api/v1/configuracao", null, Map.of("Origin", "http://localhost:3000"));

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.header("Access-Control-Allow-Origin")).isEqualTo("http://localhost:3000");
    }
}
