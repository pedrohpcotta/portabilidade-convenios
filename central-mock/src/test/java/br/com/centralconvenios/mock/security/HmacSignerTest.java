package br.com.centralconvenios.mock.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** M-01 (parcial) — vetores conhecidos gerados com openssl, de forma independente do Java. */
class HmacSignerTest {

    private static final long AGORA = 1_764_800_000L;
    private static final byte[] SECRET = "test-secret".getBytes(StandardCharsets.UTF_8);
    private static final String CHAVE = "11111111-1111-1111-1111-111111111111";
    private static final byte[] CORPO = "{\"beneficiarioId\":\"12345678900\"}".getBytes(StandardCharsets.UTF_8);
    private static final String ASSINATURA_OPENSSL = "B+QFgRYQnwiWrc/DjOEnCwJh9Z+5PPUWqLo6/BWfdlw=";

    private final HmacSigner signer = signerEm(AGORA);

    private static HmacSigner signerEm(long epochSegundos) {
        Clock clock = Clock.fixed(Instant.ofEpochSecond(epochSegundos), ZoneOffset.UTC);
        return new HmacSigner(SECRET, clock, Duration.ofSeconds(300));
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void deveCalcularSha256HexDoCorpoVazio() {
        assertThat(HmacSigner.sha256Hex(new byte[0]))
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    @Test
    void deveAssinarRequisicaoIgualAoOpenssl() {
        assertThat(signer.assinarRequisicao("POST", "/operacoes-portabilidade", "1764800000", CHAVE, CORPO))
                .isEqualTo(ASSINATURA_OPENSSL);
    }

    @Test
    void deveAssinarGetSemCorpoNemChaveIgualAoOpenssl() {
        assertThat(signer.assinarRequisicao("GET", "/beneficiarios/123/agenda?x=1", "1764800000", null, null))
                .isEqualTo("bvi32CJKWPSkWRwsBoaa9TOWI9IrFZVqnb5ZSxiFEfE=");
    }

    @Test
    void deveAceitarRequisicaoComAssinaturaValida() {
        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade", "1764800000", CHAVE, CORPO,
                ASSINATURA_OPENSSL)).isTrue();
    }

    @Test
    void deveRejeitarCorpoAdulterado() {
        byte[] adulterado = bytes("{\"beneficiarioId\":\"12345678901\"}");
        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade", "1764800000", CHAVE, adulterado,
                ASSINATURA_OPENSSL)).isFalse();
    }

    @Test
    void deveRejeitarMetodoPathOuChaveAlterados() {
        assertThat(signer.verificarRequisicao("PUT", "/operacoes-portabilidade", "1764800000", CHAVE, CORPO,
                ASSINATURA_OPENSSL)).isFalse();
        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade?x=1", "1764800000", CHAVE, CORPO,
                ASSINATURA_OPENSSL)).isFalse();
        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade", "1764800000", "outra-chave", CORPO,
                ASSINATURA_OPENSSL)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(longs = {-300, 0, 300})
    void deveAceitarTimestampDentroDaJanelaDe300Segundos(long deslocamento) {
        assertThat(signerEm(AGORA + deslocamento).timestampDentroDaJanela("1764800000")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(longs = {-301, 301})
    void deveRejeitarTimestampForaDaJanela(long deslocamento) {
        HmacSigner foraDaJanela = signerEm(AGORA + deslocamento);
        assertThat(foraDaJanela.timestampDentroDaJanela("1764800000")).isFalse();
        assertThat(foraDaJanela.verificarRequisicao("POST", "/operacoes-portabilidade", "1764800000", CHAVE, CORPO,
                ASSINATURA_OPENSSL)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "1764800000.5"})
    void deveRejeitarTimestampNaoNumerico(String timestamp) {
        assertThat(signer.timestampDentroDaJanela(timestamp)).isFalse();
    }

    @Test
    void deveRejeitarAssinaturaQueNaoEBase64SemLancarExcecao() {
        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade", "1764800000", CHAVE, CORPO,
                "%%%nao-base64%%%")).isFalse();
        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade", "1764800000", CHAVE, CORPO,
                null)).isFalse();
    }

    @Test
    void deveAssinarRespostaAmarradaAAssinaturaDaRequisicaoIgualAoOpenssl() {
        byte[] corpo = bytes("{\"protocolo\":\"PROT-1\"}");
        String assinatura = signer.assinarResposta(202, "1764800001", "REQSIG", corpo);

        assertThat(assinatura).isEqualTo("i6vMzKeExtPM/agfodgkuj7TMLVyzkx+L0QLE4QcS5Y=");
        assertThat(signer.verificarResposta(202, "1764800001", "REQSIG", corpo, assinatura)).isTrue();
        assertThat(signer.verificarResposta(202, "1764800001", "OUTRA-REQSIG", corpo, assinatura)).isFalse();
        assertThat(signer.verificarResposta(200, "1764800001", "REQSIG", corpo, assinatura)).isFalse();
    }

    @Test
    void deveAssinarRespostaComStringVaziaQuandoRequisicaoNaoTemAssinatura() {
        byte[] corpo = bytes("{\"codigo\":\"ASSINATURA_INVALIDA\"}");
        String comVazio = signer.assinarResposta(401, "1764800000", "", corpo);

        assertThat(signer.assinarResposta(401, "1764800000", null, corpo)).isEqualTo(comVazio);
        assertThat(signer.verificarResposta(401, "1764800000", "", corpo, comVazio)).isTrue();
    }

    @Test
    void deveMontarStringCanonicaDaOperacaoComParcelasOrdenadas() {
        String canonica = HmacSigner.stringCanonicaOperacao("12345678900", List.of("PAR-2", "PAR-1"),
                "NOVA-CREDORA-SA", "341", "1234", "56789-0");

        assertThat(canonica).isEqualTo("12345678900|PAR-1,PAR-2|NOVA-CREDORA-SA|341|1234|56789-0");
        assertThat(signer.assinarOperacao(canonica)).isEqualTo("CdfqzEW/VuAnJ7qv7dXMSwmO6twq1P2vVOJi6Wm8b9c=");
    }

    @Test
    void deveVerificarAssinaturaDaOperacao() {
        String canonica = HmacSigner.stringCanonicaOperacao("12345678900", List.of("PAR-1", "PAR-2"),
                "NOVA-CREDORA-SA", "341", "1234", "56789-0");
        String outraConta = HmacSigner.stringCanonicaOperacao("12345678900", List.of("PAR-1", "PAR-2"),
                "NOVA-CREDORA-SA", "341", "1234", "56789-1");

        assertThat(signer.verificarOperacao(canonica, "CdfqzEW/VuAnJ7qv7dXMSwmO6twq1P2vVOJi6Wm8b9c=")).isTrue();
        assertThat(signer.verificarOperacao(outraConta, "CdfqzEW/VuAnJ7qv7dXMSwmO6twq1P2vVOJi6Wm8b9c=")).isFalse();
    }
}
