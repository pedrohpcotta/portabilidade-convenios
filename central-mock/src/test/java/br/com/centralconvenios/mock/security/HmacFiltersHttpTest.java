package br.com.centralconvenios.mock.security;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.centralconvenios.mock.support.AssinaturaTeste;
import br.com.centralconvenios.mock.support.EcoController;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** M-01 — mesmo contrato, agora pela rede real (Tomcat + JDK HttpClient), como o backend vai chamar. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(EcoController.class)
class HmacFiltersHttpTest {

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int porta;

    @Test
    void deveAceitarRequisicaoAssinadaPelaRedeEDevolverRespostaAssinada() throws Exception {
        String corpo = "{\"beneficiarioId\":\"12345678900\"}";
        String path = "/teste/eco?x=a%20b";
        String ts = AssinaturaTeste.agora();
        String assinatura = AssinaturaTeste.signer().assinarRequisicao("POST", path, ts, "chave-1",
                corpo.getBytes(StandardCharsets.UTF_8));

        HttpResponse<byte[]> resposta = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + porta + path))
                .header("X-Key-Id", AssinaturaTeste.KEY_ID)
                .header("X-Timestamp", ts)
                .header("X-Signature", assinatura)
                .header("Idempotency-Key", "chave-1")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(corpo))
                .build(), HttpResponse.BodyHandlers.ofByteArray());

        assertThat(resposta.statusCode()).isEqualTo(200);
        assertThat(new String(resposta.body(), StandardCharsets.UTF_8)).isEqualTo(corpo);
        assertThat(AssinaturaTeste.signer().verificarResposta(200,
                resposta.headers().firstValue("X-Timestamp").orElseThrow(), assinatura, resposta.body(),
                resposta.headers().firstValue("X-Signature").orElseThrow())).isTrue();
    }

    @Test
    void deveResponder401AssinadoComStringVaziaPelaRede() throws Exception {
        HttpResponse<byte[]> resposta = http.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/teste/eco")).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());

        assertThat(resposta.statusCode()).isEqualTo(401);
        assertThat(AssinaturaTeste.signer().verificarResposta(401,
                resposta.headers().firstValue("X-Timestamp").orElseThrow(), "", resposta.body(),
                resposta.headers().firstValue("X-Signature").orElseThrow())).isTrue();
    }
}
