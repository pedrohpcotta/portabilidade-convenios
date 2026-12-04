package br.com.centralconvenios.mock.support;

import br.com.centralconvenios.mock.security.HmacSigner;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Lado "cliente" nos testes: assina requisições e verifica respostas como o backend fará. */
public final class AssinaturaTeste {

    public static final String KEY_ID = "plataforma-portabilidade";
    public static final String SECRET = "test-secret";

    private static final HmacSigner SIGNER =
            new HmacSigner(SECRET.getBytes(StandardCharsets.UTF_8), Clock.systemUTC(), Duration.ofSeconds(300));

    private AssinaturaTeste() {
    }

    public static HmacSigner signer() {
        return SIGNER;
    }

    public static String agora() {
        return String.valueOf(Instant.now().getEpochSecond());
    }

    public static MockHttpServletRequestBuilder get(String pathComQuery) {
        return assinada("GET", pathComQuery, null, null, agora());
    }

    public static MockHttpServletRequestBuilder post(String path, String corpoJson) {
        return assinada("POST", path, null, corpoJson, agora());
    }

    public static MockHttpServletRequestBuilder post(String path, String idempotencyKey, String corpoJson) {
        return assinada("POST", path, idempotencyKey, corpoJson, agora());
    }

    public static MockHttpServletRequestBuilder assinada(String metodo, String pathComQuery, String idempotencyKey,
                                                         String corpoJson, String timestamp) {
        byte[] corpo = corpoJson == null ? new byte[0] : corpoJson.getBytes(StandardCharsets.UTF_8);
        String assinatura = SIGNER.assinarRequisicao(metodo, pathComQuery, timestamp, idempotencyKey, corpo);
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.request(HttpMethod.valueOf(metodo), pathComQuery)
                .header("X-Key-Id", KEY_ID)
                .header("X-Timestamp", timestamp)
                .header("X-Signature", assinatura)
                .header("X-Correlation-Id", "teste");
        if (idempotencyKey != null) {
            builder.header("Idempotency-Key", idempotencyKey);
        }
        if (corpoJson != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(corpo);
        }
        return builder;
    }

    /** Verifica X-Timestamp/X-Signature da resposta contra a assinatura enviada na requisição ("" se ausente). */
    public static boolean respostaAssinadaCorretamente(MockHttpServletResponse resposta, String assinaturaRequisicao) {
        String timestamp = resposta.getHeader("X-Timestamp");
        String assinatura = resposta.getHeader("X-Signature");
        if (timestamp == null || assinatura == null) {
            return false;
        }
        return SIGNER.verificarResposta(resposta.getStatus(), timestamp, assinaturaRequisicao,
                resposta.getContentAsByteArray(), assinatura);
    }
}
