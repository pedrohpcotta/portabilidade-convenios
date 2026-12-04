package br.com.portabilidade.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** T3.1 — binding e validação de app.* (02 §Configuração). */
class AppPropertiesTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AppProperties.class)
    static class Config {
    }

    private static final List<String> VALIDAS = List.of(
            "app.zone=America/Sao_Paulo",
            "app.credor-cessionario=NOVA-CREDORA-SA",
            "app.termo-versao=v1",
            "app.cors.allowed-origins=http://localhost:5173,http://localhost:3000",
            "app.central.base-url=http://localhost:8081",
            "app.central.key-id=plataforma-portabilidade",
            "app.central.hmac-secret=segredo",
            "app.central.connect-timeout=2s",
            "app.central.read-timeout=3s",
            "app.central.clock-skew-tolerance=300s",
            "app.envio.base-delay=1s",
            "app.envio.max-delay=30s",
            "app.envio.max-tentativas=6",
            "app.consulta.base-delay=2s",
            "app.consulta.max-delay=30s",
            "app.consulta.max-tentativas=30",
            "app.consulta.prazo-maximo=10m",
            "app.workers.enabled=true",
            "app.workers.poll-interval=1s",
            "app.workers.batch-size=20");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class,
                    ValidationAutoConfiguration.class))
            .withUserConfiguration(Config.class);

    private static String[] com(String chave, String valor) {
        List<String> props = new ArrayList<>(VALIDAS.stream().filter(p -> !p.startsWith(chave + "=")).toList());
        if (valor != null) {
            props.add(chave + "=" + valor);
        }
        return props.toArray(String[]::new);
    }

    @Test
    void deveFazerOBindingDeTodasAsChaves() {
        runner.withPropertyValues(VALIDAS.toArray(String[]::new)).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            AppProperties p = ctx.getBean(AppProperties.class);
            assertThat(p.zone()).isEqualTo(ZoneId.of("America/Sao_Paulo"));
            assertThat(p.termoVersao()).isEqualTo("v1");
            assertThat(p.cors().allowedOrigins()).containsExactly("http://localhost:5173", "http://localhost:3000");
            assertThat(p.central().baseUrl()).isEqualTo(URI.create("http://localhost:8081"));
            assertThat(p.central().readTimeout()).isEqualTo(Duration.ofSeconds(3));
            assertThat(p.central().clockSkewTolerance()).isEqualTo(Duration.ofSeconds(300));
            assertThat(p.envio().maxTentativas()).isEqualTo(6);
            assertThat(p.consulta().prazoMaximo()).isEqualTo(Duration.ofMinutes(10));
            assertThat(p.workers().batchSize()).isEqualTo(20);
        });
    }

    @ParameterizedTest(name = "sem {0}")
    @ValueSource(strings = {"app.central.base-url", "app.central.key-id", "app.central.hmac-secret",
            "app.central.read-timeout", "app.zone", "app.credor-cessionario",
            "app.termo-versao", "app.cors.allowed-origins"})
    void deveFalharSemChaveObrigatoria(String chave) {
        runner.withPropertyValues(com(chave, null)).run(ctx -> falhouPorCausaDe(ctx.getStartupFailure(), chave));
    }

    @ParameterizedTest(name = "{0} inválido")
    @ValueSource(strings = {"app.central.connect-timeout=0s", "app.central.read-timeout=-1s",
            "app.envio.max-tentativas=0", "app.consulta.max-tentativas=0", "app.consulta.prazo-maximo=0s",
            "app.workers.batch-size=0", "app.envio.base-delay=0s"})
    void deveFalharComValorInvalido(String propriedade) {
        String[] kv = propriedade.split("=", 2);
        runner.withPropertyValues(com(kv[0], kv[1])).run(ctx -> falhouPorCausaDe(ctx.getStartupFailure(), kv[0]));
    }

    /** A falha tem que ser a validação DAQUELE campo (ex.: app.central.read-timeout → central.readTimeout). */
    private static void falhouPorCausaDe(Throwable falha, String chave) {
        StringBuilder campo = new StringBuilder();
        boolean maiuscula = false;
        for (char c : chave.substring("app.".length()).toCharArray()) {
            if (c == '-') {
                maiuscula = true;
            } else {
                campo.append(maiuscula ? Character.toUpperCase(c) : c);
                maiuscula = false;
            }
        }
        assertThat(falha).as("o contexto deveria falhar").isNotNull();
        StringBuilder mensagens = new StringBuilder();
        for (Throwable t = falha; t != null; t = t.getCause()) {
            mensagens.append(t.getMessage()).append('\n');
        }
        assertThat(mensagens.toString()).contains("'" + campo + "'");
    }
}
