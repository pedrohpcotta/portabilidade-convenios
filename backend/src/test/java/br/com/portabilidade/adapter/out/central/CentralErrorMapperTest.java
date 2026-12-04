package br.com.portabilidade.adapter.out.central;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.port.out.central.CentralErroClienteException;
import br.com.portabilidade.application.port.out.central.CentralIndisponivelException;
import br.com.portabilidade.application.port.out.central.CentralIntegracaoException;
import br.com.portabilidade.application.port.out.central.CentralRejeicaoException;
import br.com.portabilidade.application.port.out.central.CentralRespostaInvalidaException;
import br.com.portabilidade.application.port.out.central.CentralTimeoutException;
import br.com.portabilidade.application.port.out.central.StatusCentral;
import com.fasterxml.jackson.core.type.TypeReference;
import java.io.IOException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.web.client.ResourceAccessException;

/**
 * U-07 — cada linha da tabela de 06 §4 (com D25, D26, D28) vira a exceção e a retentabilidade corretas.
 * As mesmas linhas são exercitadas pela rede, contra o WireMock, em {@code CentralConveniosHttpClientFalhasTest}.
 */
class CentralErrorMapperTest {

    private final CentralErrorMapper mapper = new CentralErrorMapper(Jackson2ObjectMapperBuilder.json().build());

    private static HttpHeaders semHeaders() {
        return new HttpHeaders();
    }

    private static HttpHeaders retryAfter(String valor) {
        HttpHeaders h = new HttpHeaders();
        h.add(HttpHeaders.RETRY_AFTER, valor);
        return h;
    }

    private static byte[] erro(String codigo) {
        return ("{\"codigo\":\"" + codigo + "\",\"mensagem\":\"Mensagem da Central.\"}")
                .getBytes(StandardCharsets.UTF_8);
    }

    // ---------- status HTTP ----------

    static Stream<Arguments> statusMapeados() {
        return Stream.of(
                // situação, status, corpo, exceção, retentável
                Arguments.of("500", 500, erro("ERRO_INTERNO"), CentralIndisponivelException.class, true),
                Arguments.of("502", 502, new byte[0], CentralIndisponivelException.class, true),
                Arguments.of("503", 503, erro("CENTRAL_INDISPONIVEL"), CentralIndisponivelException.class, true),
                Arguments.of("504 (D26)", 504, erro("CENTRAL_TIMEOUT"), CentralTimeoutException.class, true),
                Arguments.of("429", 429, new byte[0], CentralIndisponivelException.class, true),
                Arguments.of("418 não previsto", 418, new byte[0], CentralRespostaInvalidaException.class, true),
                Arguments.of("301 não previsto", 301, new byte[0], CentralRespostaInvalidaException.class, true),
                Arguments.of("200 fora do esperado", 200, new byte[0], CentralRespostaInvalidaException.class, true),
                Arguments.of("422 com código", 422, erro("PARCELA_INDISPONIVEL"), CentralRejeicaoException.class, false),
                Arguments.of("422 sem código legível", 422, "<html>".getBytes(StandardCharsets.UTF_8),
                        CentralRespostaInvalidaException.class, true),
                Arguments.of("422 com JSON sem codigo", 422, "{}".getBytes(StandardCharsets.UTF_8),
                        CentralRespostaInvalidaException.class, true),
                Arguments.of("403 AUTORIZACAO_NAO_ENCONTRADA", 403, erro("AUTORIZACAO_NAO_ENCONTRADA"),
                        CentralRejeicaoException.class, false),
                Arguments.of("403 outro código", 403, erro("OUTRA_COISA"), CentralErroClienteException.class, false),
                Arguments.of("400", 400, erro("DADOS_INVALIDOS"), CentralErroClienteException.class, false),
                Arguments.of("401", 401, erro("ASSINATURA_INVALIDA"), CentralErroClienteException.class, false),
                Arguments.of("404", 404, erro("PROTOCOLO_NAO_ENCONTRADO"), CentralErroClienteException.class, false),
                Arguments.of("404 sem corpo", 404, new byte[0], CentralErroClienteException.class, false));
    }

    @ParameterizedTest(name = "{0} → {3}")
    @MethodSource("statusMapeados")
    void deveMapearStatusParaExcecaoERetentabilidade(String situacao, int status, byte[] corpo,
                                                     Class<? extends CentralIntegracaoException> esperada,
                                                     boolean retentavel) {
        CentralIntegracaoException ex = mapper.deStatus(status, semHeaders(), corpo);

        assertThat(ex).isExactlyInstanceOf(esperada);
        assertThat(ex.retentavel()).isEqualTo(retentavel);
        assertThat(ex.httpStatus()).isEqualTo(status);
    }

    @Test
    void rejeicaoDeveCarregarCodigoEMensagemDaCentral() {
        CentralRejeicaoException ex = (CentralRejeicaoException) mapper.deStatus(422, semHeaders(),
                erro("IDEMPOTENCY_KEY_REUTILIZADA"));

        assertThat(ex.codigo()).isEqualTo("IDEMPOTENCY_KEY_REUTILIZADA");
        assertThat(ex.mensagemCentral()).isEqualTo("Mensagem da Central.");
    }

    @Test
    void erroClienteDeveCarregarOCodigoQuandoLegivel() {
        CentralErroClienteException ex = (CentralErroClienteException) mapper.deStatus(401, semHeaders(),
                erro("ASSINATURA_INVALIDA"));

        assertThat(ex.codigo()).isEqualTo("ASSINATURA_INVALIDA");
    }

    @Test
    void quatrocentosEVinteENoveComRetryAfterDeveCarregarORetryAfter() {
        CentralIntegracaoException ex = mapper.deStatus(429, retryAfter("7"), new byte[0]);

        assertThat(ex).isExactlyInstanceOf(CentralIndisponivelException.class);
        assertThat(ex.retentavel()).isTrue();
        assertThat(ex.retryAfter()).contains(Duration.ofSeconds(7));
    }

    @ParameterizedTest(name = "Retry-After \"{0}\" é ignorado")
    @ValueSource(strings = {"abc", "-1", "Wed, 21 Oct 2015 07:28:00 GMT", "1.5", " ", "99999999999999999999"})
    void quatrocentosEVinteENoveComRetryAfterInvalidoFicaSemRetryAfter(String valor) {
        CentralIntegracaoException ex = mapper.deStatus(429, retryAfter(valor), new byte[0]);

        assertThat(ex).isExactlyInstanceOf(CentralIndisponivelException.class);
        assertThat(ex.retryAfter()).isEmpty();
    }

    @Test
    void erroQueNaoE429NaoCarregaRetryAfterMesmoComHeader() {
        assertThat(mapper.deStatus(503, retryAfter("4"), new byte[0]).retryAfter()).isEmpty();
    }

    // ---------- 204 pendente (D25) ----------

    @Test
    void pendenteSemRetryAfterUsaOBaseDelay() {
        assertThat(mapper.pendente(semHeaders(), Duration.ofSeconds(2)))
                .isEqualTo(new StatusCentral.Pendente(Duration.ofSeconds(2)));
    }

    @Test
    void pendenteComRetryAfterValidoUsaORetryAfter() {
        assertThat(mapper.pendente(retryAfter("3"), Duration.ofSeconds(2)))
                .isEqualTo(new StatusCentral.Pendente(Duration.ofSeconds(3)));
    }

    @ParameterizedTest(name = "Retry-After \"{0}\" → base-delay")
    @ValueSource(strings = {"x", "-2", "Wed, 21 Oct 2015 07:28:00 GMT", ""})
    void pendenteComRetryAfterInvalidoUsaOBaseDelay(String valor) {
        assertThat(mapper.pendente(retryAfter(valor), Duration.ofSeconds(2)))
                .isEqualTo(new StatusCentral.Pendente(Duration.ofSeconds(2)));
    }

    // ---------- transporte (D28) ----------

    static Stream<Arguments> falhasDeTransporte() {
        return Stream.of(
                Arguments.of("connection refused", new ConnectException("Connection refused"),
                        CentralIndisponivelException.class),
                Arguments.of("host desconhecido", new UnknownHostException("central.invalida"),
                        CentralIndisponivelException.class),
                Arguments.of("endereço não resolvido", new UnresolvedAddressException(),
                        CentralIndisponivelException.class),
                Arguments.of("conexão fechada", new IOException("HTTP/1.1 header parser received no bytes"),
                        CentralIndisponivelException.class),
                Arguments.of("read timeout", new HttpTimeoutException("request timed out"),
                        CentralTimeoutException.class),
                Arguments.of("connect timeout", new HttpConnectTimeoutException("HTTP connect timed out"),
                        CentralTimeoutException.class),
                Arguments.of("refused embrulhado pelo RestClient",
                        new ResourceAccessException("I/O error", new ConnectException("Connection refused")),
                        CentralIndisponivelException.class),
                Arguments.of("timeout embrulhado pelo RestClient",
                        new ResourceAccessException("I/O error", new HttpTimeoutException("request timed out")),
                        CentralTimeoutException.class));
    }

    @ParameterizedTest(name = "{0} → {2}")
    @MethodSource("falhasDeTransporte")
    void deveMapearFalhaDeTransporte(String situacao, Throwable falha,
                                    Class<? extends CentralIntegracaoException> esperada) {
        CentralIntegracaoException ex = mapper.deTransporte(falha);

        assertThat(ex).isExactlyInstanceOf(esperada);
        assertThat(ex.retentavel()).isTrue();
        assertThat(ex.httpStatus()).isNull();
        assertThat(ex.getCause()).isNotNull();
    }

    @Test
    void falhaQueJaEDaCentralPassaIntacta() {
        CentralRespostaInvalidaException original = CentralErrorMapper.assinaturaInvalida("teste");

        assertThat(mapper.deTransporte(new ResourceAccessException("x", new IOException(original))))
                .isSameAs(original);
    }

    // ---------- corpo: assinatura, JSON, campo obrigatório ----------

    @Test
    void assinaturaInvalidaERespostaInvalidaRetentavel() {
        CentralRespostaInvalidaException ex = CentralErrorMapper.assinaturaInvalida("HMAC não confere");

        assertThat(ex.retentavel()).isTrue();
        assertThat(ex).hasMessageContaining("HMAC não confere");
    }

    record Protocolo(String protocolo) {
    }

    @ParameterizedTest(name = "JSON malformado: {0}")
    @ValueSource(strings = {"{\"protocolo\":\"PROT-1\"", "<html>", "", "[1,2]"})
    void jsonMalformadoERespostaInvalida(String corpo) {
        assertThatThrownBy(() -> mapper.ler(corpo.getBytes(StandardCharsets.UTF_8), Protocolo.class))
                .isExactlyInstanceOf(CentralRespostaInvalidaException.class)
                .satisfies(e -> assertThat(((CentralIntegracaoException) e).retentavel()).isTrue());
    }

    @Test
    void jsonValidoEDesserializadoComTiposGenericos() {
        List<Protocolo> lista = mapper.ler("[{\"protocolo\":\"PROT-1\",\"extra\":1}]"
                .getBytes(StandardCharsets.UTF_8), new TypeReference<>() { });

        assertThat(lista).containsExactly(new Protocolo("PROT-1"));
    }

    @ParameterizedTest(name = "protocolo \"{0}\" ausente")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void campoObrigatorioAusenteERespostaInvalida(String valor) {
        assertThatThrownBy(() -> CentralErrorMapper.exigir(valor, "protocolo"))
                .isExactlyInstanceOf(CentralRespostaInvalidaException.class)
                .hasMessageContaining("protocolo");
    }

    @Test
    void campoObrigatorioPresenteEDevolvido() {
        assertThat(CentralErrorMapper.exigir("PROT-1", "protocolo")).isEqualTo("PROT-1");
    }
}
