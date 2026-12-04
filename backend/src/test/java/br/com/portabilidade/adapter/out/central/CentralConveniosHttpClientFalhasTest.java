package br.com.portabilidade.adapter.out.central;

import static br.com.portabilidade.adapter.out.central.CentralConveniosHttpClientContratoTest.client;
import static br.com.portabilidade.adapter.out.central.CentralConveniosHttpClientContratoTest.envio;
import static br.com.portabilidade.adapter.out.central.CentralStub.erro;
import static br.com.portabilidade.adapter.out.central.CentralStub.json;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import br.com.portabilidade.adapter.out.central.AssinaturaResponseTransformer.Modo;
import br.com.portabilidade.application.port.out.central.CentralErroClienteException;
import br.com.portabilidade.application.port.out.central.CentralIndisponivelException;
import br.com.portabilidade.application.port.out.central.CentralIntegracaoException;
import br.com.portabilidade.application.port.out.central.CentralRejeicaoException;
import br.com.portabilidade.application.port.out.central.CentralRespostaInvalidaException;
import br.com.portabilidade.application.port.out.central.CentralTimeoutException;
import br.com.portabilidade.application.port.out.central.EnvioAceito;
import br.com.portabilidade.application.port.out.central.StatusCentral;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * T3.5 — cada linha da tabela de 06 §4 (com D25–D28) exercitada pela rede contra o WireMock: a mesma tabela do
 * U-07, agora com HTTP, assinatura e timeouts de verdade.
 */
class CentralConveniosHttpClientFalhasTest {

    @RegisterExtension
    static WireMockExtension wm = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().extensions(CentralStub.transformer()))
            .build();

    private final CentralStub stub = new CentralStub(wm);
    private CentralConveniosHttpClient client;

    @BeforeEach
    void criarClient() {
        client = client(wm.baseUrl());
    }

    @AfterEach
    void conferirRequisicoes() {
        stub.verificarRequisicoesAssinadas();
    }

    private static <T extends CentralIntegracaoException> T falha(Class<T> tipo, Runnable chamada) {
        T ex = catchThrowableOfType(tipo, chamada::run);
        assertThat(ex).as("esperava %s", tipo.getSimpleName()).isNotNull();
        return ex;
    }

    private void enviar() {
        client.enviarOperacao(envio(UUID.randomUUID()));
    }

    // ---------- indisponível / timeout por status ----------

    @ParameterizedTest(name = "{0} → CentralIndisponivelException")
    @ValueSource(ints = {500, 502, 503})
    void erroDoServidorEIndisponivelRetentavel(int status) {
        stub.envioFalha(status);

        CentralIndisponivelException ex = falha(CentralIndisponivelException.class, this::enviar);

        assertThat(ex.retentavel()).isTrue();
        assertThat(ex.httpStatus()).isEqualTo(status);
    }

    @Test
    void quinhentosEQuatroETimeoutRetentavel() {
        stub.envioFalha(504, erro("CENTRAL_TIMEOUT"));

        assertThat(falha(CentralTimeoutException.class, this::enviar).retentavel()).isTrue();
    }

    @Test
    void quatrocentosEVinteENoveComRetryAfter() {
        stub.responder(post(CentralStub.ENVIO), json(429, erro("LIMITE")).withHeader("Retry-After", "7"));

        CentralIndisponivelException ex = falha(CentralIndisponivelException.class, this::enviar);

        assertThat(ex.retentavel()).isTrue();
        assertThat(ex.retryAfter()).contains(Duration.ofSeconds(7));
    }

    @Test
    void quatrocentosEVinteENoveComRetryAfterInvalidoFicaSemRetryAfter() {
        stub.responder(post(CentralStub.ENVIO), json(429, erro("LIMITE")).withHeader("Retry-After", "amanhã"));

        assertThat(falha(CentralIndisponivelException.class, this::enviar).retryAfter()).isEmpty();
    }

    // ---------- resposta inválida ----------

    @ParameterizedTest(name = "status não previsto {0} → CentralRespostaInvalidaException")
    @ValueSource(ints = {418, 200, 201, 302})
    void statusNaoPrevistoERespostaInvalida(int status) {
        stub.envioFalha(status, "{\"protocolo\":\"PROT-1\"}");

        CentralRespostaInvalidaException ex = falha(CentralRespostaInvalidaException.class, this::enviar);

        assertThat(ex.retentavel()).isTrue();
        assertThat(ex.httpStatus()).isEqualTo(status);
    }

    @Test
    void jsonMalformadoERespostaInvalida() {
        stub.responder(post(CentralStub.ENVIO), json(202, "{\"protocolo\":\"PROT-1\""));

        falha(CentralRespostaInvalidaException.class, this::enviar);
    }

    @ParameterizedTest(name = "corpo {0} → campo obrigatório ausente")
    @ValueSource(strings = {"{\"protocolo\":\"\"}", "{}", "{\"protocolo\":null}"})
    void protocoloAusenteOuVazioERespostaInvalida(String corpo) {
        stub.responder(post(CentralStub.ENVIO), json(202, corpo));

        assertThat(falha(CentralRespostaInvalidaException.class, this::enviar)).hasMessageContaining("protocolo");
    }

    @ParameterizedTest(name = "assinatura {0} → CentralRespostaInvalidaException")
    @EnumSource(value = Modo.class, names = {"CORROMPIDA", "OUTRA_REQUISICAO", "AUSENTE", "TIMESTAMP_VELHO"})
    void respostaSemAssinaturaValidaERecusadaAntesDeDesserializar(Modo modo) {
        stub.responder(post(CentralStub.ENVIO), json(202, "{\"protocolo\":\"PROT-1\"}"), modo);

        falha(CentralRespostaInvalidaException.class, this::enviar);
    }

    @Test
    void metodosNomeadosDoStubParaAssinaturaInvalida() {
        stub.respostaComAssinaturaInvalida();
        falha(CentralRespostaInvalidaException.class, this::enviar);

        wm.resetMappings();
        stub.respostaAssinadaParaOutraRequisicao();
        falha(CentralRespostaInvalidaException.class, this::enviar);
    }

    @Test
    void erroComAssinaturaInvalidaTambemERecusado() {
        // mesmo um 422 "legítimo" não é aceito sem assinatura válida (D27: verifica antes do status)
        stub.responder(post(CentralStub.ENVIO), json(422, erro("PARCELA_INDISPONIVEL")), Modo.CORROMPIDA);

        falha(CentralRespostaInvalidaException.class, this::enviar);
    }

    @Test
    void statusDaOperacaoDesconhecidoERespostaInvalida() {
        stub.responder(get(CentralStub.ENVIO + "/PROT-1"),
                json(200, "{\"protocolo\":\"PROT-1\",\"status\":\"PENDENTE\",\"motivoRejeicao\":null}"));

        falha(CentralRespostaInvalidaException.class, () -> client.consultarStatus("PROT-1"));
    }

    @Test
    void agendaComStatusDeParcelaDesconhecidoERespostaInvalida() {
        stub.agendaRetorna("123", "[{\"parcelaId\":\"PAR-1\",\"convenioId\":\"CONV-001\",\"valor\":10.00,"
                + "\"dataDesconto\":\"2027-01-05\",\"status\":\"CANCELADA\"}]");

        falha(CentralRespostaInvalidaException.class, () -> client.consultarAgenda("123"));
    }

    @Test
    void agendaSemValorERespostaInvalida() {
        stub.agendaRetorna("123", "[{\"parcelaId\":\"PAR-1\",\"convenioId\":\"CONV-001\","
                + "\"dataDesconto\":\"2027-01-05\",\"status\":\"ABERTA\"}]");

        assertThat(falha(CentralRespostaInvalidaException.class, () -> client.consultarAgenda("123")))
                .hasMessageContaining("valor");
    }

    // ---------- rejeição / erro de cliente ----------

    @Test
    void quatrocentosEVinteEDoisComCodigoERejeicaoNaoRetentavel() {
        stub.envioFalha(422, erro("PARCELA_INDISPONIVEL"));

        CentralRejeicaoException ex = falha(CentralRejeicaoException.class, this::enviar);

        assertThat(ex.retentavel()).isFalse();
        assertThat(ex.codigo()).isEqualTo("PARCELA_INDISPONIVEL");
    }

    @Test
    void autorizacaoNaoEncontradaNaAgendaERejeicao() {
        stub.responder(get("/beneficiarios/123/agenda"), json(403, erro("AUTORIZACAO_NAO_ENCONTRADA")));

        CentralRejeicaoException ex = falha(CentralRejeicaoException.class, () -> client.consultarAgenda("123"));

        assertThat(ex.codigo()).isEqualTo("AUTORIZACAO_NAO_ENCONTRADA");
        assertThat(ex.retentavel()).isFalse();
    }

    @ParameterizedTest(name = "{0} → CentralErroClienteException")
    @ValueSource(ints = {400, 401, 404})
    void erroDeClienteNaoRetentavel(int status) {
        stub.envioFalha(status, erro("QUALQUER"));

        CentralErroClienteException ex = falha(CentralErroClienteException.class, this::enviar);

        assertThat(ex.retentavel()).isFalse();
        assertThat(ex.httpStatus()).isEqualTo(status);
    }

    // ---------- 204 pendente e Retry-After (D25) ----------

    @Test
    void pendenteSemRetryAfterUsaOBaseDelayDaConsulta() {
        stub.statusPendente("PROT-1", null);

        assertThat(client.consultarStatus("PROT-1")).isEqualTo(new StatusCentral.Pendente(Duration.ofSeconds(2)));
    }

    @ParameterizedTest(name = "Retry-After \"{0}\" → base-delay")
    @ValueSource(strings = {"x", "-3", "Wed, 21 Oct 2015 07:28:00 GMT"})
    void pendenteComRetryAfterInvalidoUsaOBaseDelay(String valor) {
        stub.statusPendente("PROT-1", valor);

        assertThat(client.consultarStatus("PROT-1")).isEqualTo(new StatusCentral.Pendente(Duration.ofSeconds(2)));
    }

    // ---------- transporte de verdade ----------

    @Test
    void readTimeoutRealViraCentralTimeoutEmCercaDeTresSegundos() {
        stub.responder(post(CentralStub.ENVIO), json(202, "{\"protocolo\":\"PROT-1\"}")
                .withFixedDelay(CentralStub.DELAY_MAIOR_QUE_READ_TIMEOUT_MS));

        long inicio = System.nanoTime();
        CentralTimeoutException ex = assertTimeoutPreemptively(Duration.ofSeconds(6),
                () -> falha(CentralTimeoutException.class, this::enviar));
        Duration decorrido = Duration.ofNanos(System.nanoTime() - inicio);

        assertThat(ex.retentavel()).isTrue();
        assertThat(ex.httpStatus()).isNull();
        assertThat(decorrido).isBetween(Duration.ofMillis(2_900), Duration.ofMillis(4_900));
    }

    @Test
    void connectionRefusedEmPortaFechadaViraIndisponivelRapido() throws IOException {
        int portaFechada;
        try (ServerSocket s = new ServerSocket(0)) {
            portaFechada = s.getLocalPort();
        }
        CentralConveniosHttpClient semCentral = client("http://localhost:" + portaFechada);

        CentralIndisponivelException ex = assertTimeoutPreemptively(Duration.ofSeconds(1),
                () -> falha(CentralIndisponivelException.class, () -> semCentral.listarConvenios()));

        assertThat(ex.retentavel()).isTrue();
        assertThat(ex.httpStatus()).isNull();
    }

    @ParameterizedTest(name = "conexão {0} → CentralIndisponivelException")
    @EnumSource(value = Fault.class, names = {"CONNECTION_RESET_BY_PEER", "EMPTY_RESPONSE"})
    void conexaoFechadaViraIndisponivel(Fault fault) {
        stub.responder(post(CentralStub.ENVIO), aResponse().withFault(fault));

        Supplier<CentralIndisponivelException> chamada = () -> falha(CentralIndisponivelException.class,
                this::enviar);
        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(4), chamada::get).retentavel()).isTrue();
    }

    @Test
    void timeoutDepoisAceitaRetryRecebeOMesmoProtocoloComAMesmaIdempotencyKey() {
        UUID chave = UUID.randomUUID();
        stub.envioTimeoutDepoisAceita("PROT-real");

        assertTimeoutPreemptively(Duration.ofSeconds(6),
                () -> falha(CentralTimeoutException.class, () -> client.enviarOperacao(envio(chave))));
        EnvioAceito retry = client.enviarOperacao(envio(chave));

        assertThat(retry).isEqualTo(new EnvioAceito("PROT-real", true));
        wm.verify(2, postRequestedFor(urlEqualTo(CentralStub.ENVIO))
                .withHeader("Idempotency-Key", equalTo(chave.toString())));
    }
}
