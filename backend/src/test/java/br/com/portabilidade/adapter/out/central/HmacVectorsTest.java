package br.com.portabilidade.adapter.out.central;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * D22 — golden vectors de HMAC gerados por {@code scripts/gerar-hmac-vectors.sh} (openssl). O mesmo arquivo está
 * no central-mock, cujo HmacSigner (sem código compartilhado) passa nos mesmos vetores.
 */
class HmacVectorsTest {

    private static final String ARQUIVO = "hmac-test-vectors.json";
    private static final JsonNode VETORES = carregar();
    private static final HmacSigner SIGNER = new HmacSigner(VETORES.get("secret").asText(),
            Clock.fixed(Instant.ofEpochSecond(VETORES.get("requisicoes").get(0).get("timestamp").asLong()),
                    ZoneOffset.UTC),
            Duration.ofSeconds(300));

    private static JsonNode carregar() {
        try (InputStream in = HmacVectorsTest.class.getResourceAsStream("/" + ARQUIVO)) {
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Stream<JsonNode> casos(String grupo) {
        return StreamSupport.stream(VETORES.get(grupo).spliterator(), false);
    }

    static Stream<JsonNode> requisicoes() {
        return casos("requisicoes");
    }

    static Stream<JsonNode> respostas() {
        return casos("respostas");
    }

    static Stream<JsonNode> operacoes() {
        return casos("operacoes");
    }

    private static byte[] corpo(JsonNode v) {
        return v.get("corpo").asText().getBytes(StandardCharsets.UTF_8);
    }

    private static String idempotencyKey(JsonNode v) {
        String idem = v.get("idempotencyKey").asText();
        return idem.isEmpty() ? null : idem;
    }

    @Test
    void arquivoEIdenticoAoDoCentralMock() throws IOException {
        // surefire roda com o diretório do módulo como working dir
        Path doBackend = Path.of("src/test/resources", ARQUIVO);
        Path doMock = Path.of("../central-mock/src/test/resources", ARQUIVO);

        assertThat(doMock).as("vetores do central-mock").exists();
        assertThat(Files.readAllBytes(doBackend)).isEqualTo(Files.readAllBytes(doMock));
    }

    @Test
    void arquivoTemOsCasosExigidos() {
        assertThat(VETORES.get("requisicoes")).anySatisfy(r -> {
            assertThat(r.get("metodo").asText()).isEqualTo("GET");
            assertThat(r.get("corpo").asText()).isEmpty();
        });
        assertThat(VETORES.get("requisicoes")).anySatisfy(r -> {
            assertThat(r.get("metodo").asText()).isEqualTo("POST");
            assertThat(r.get("idempotencyKey").asText()).isNotEmpty();
            assertThat(r.get("corpo").asText()).isNotEmpty();
        });
        assertThat(VETORES.get("requisicoes")).anySatisfy(r ->
                assertThat(r.get("pathComQuery").asText()).contains("?"));
        assertThat(VETORES.get("respostas")).anySatisfy(r -> {
            assertThat(r.get("status").asInt()).isEqualTo(401);
            assertThat(r.get("assinaturaRequisicao").asText()).isEmpty();
        });
    }

    @ParameterizedTest(name = "requisição: {0}")
    @MethodSource("requisicoes")
    void deveAssinarEVerificarARequisicaoComoOVetor(JsonNode v) {
        assertThat(HmacSigner.sha256Hex(corpo(v))).isEqualTo(v.get("sha256Corpo").asText());
        assertThat(SIGNER.assinarRequisicao(v.get("metodo").asText(), v.get("pathComQuery").asText(),
                v.get("timestamp").asText(), idempotencyKey(v), corpo(v))).isEqualTo(v.get("assinatura").asText());
        assertThat(SIGNER.verificarRequisicao(v.get("metodo").asText(), v.get("pathComQuery").asText(),
                v.get("timestamp").asText(), idempotencyKey(v), corpo(v), v.get("assinatura").asText())).isTrue();
    }

    @ParameterizedTest(name = "resposta: {0}")
    @MethodSource("respostas")
    void deveAssinarEVerificarARespostaComoOVetor(JsonNode v) {
        String assinaturaRequisicao = v.get("assinaturaRequisicao").asText();
        assertThat(SIGNER.assinarResposta(v.get("status").asInt(), v.get("timestamp").asText(),
                assinaturaRequisicao, corpo(v))).isEqualTo(v.get("assinatura").asText());
        assertThat(SIGNER.verificarResposta(v.get("status").asInt(), v.get("timestamp").asText(),
                assinaturaRequisicao, corpo(v), v.get("assinatura").asText())).isTrue();
    }

    @ParameterizedTest(name = "operação: {0}")
    @MethodSource("operacoes")
    void deveMontarAStringCanonicaEAssinarAOperacaoComoOVetor(JsonNode v) {
        List<String> parcelas = new ArrayList<>();
        v.get("parcelas").forEach(p -> parcelas.add(p.asText()));
        String canonica = HmacSigner.stringCanonicaOperacao(v.get("beneficiarioId").asText(), parcelas,
                v.get("credorCessionario").asText(), v.get("banco").asText(), v.get("agencia").asText(),
                v.get("conta").asText());

        assertThat(canonica).isEqualTo(v.get("stringCanonica").asText());
        assertThat(SIGNER.assinarOperacao(canonica)).isEqualTo(v.get("assinatura").asText());
    }
}
