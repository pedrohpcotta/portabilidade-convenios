package br.com.portabilidade.adapter.out.central;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** U-06 — HmacSigner do backend (cópia independente da do mock, ADR-0003). */
class HmacSignerTest {

    private static final long AGORA = 1_798_761_600L;
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(AGORA), ZoneOffset.UTC);
    private static final byte[] CORPO = "{\"beneficiarioId\":\"12345678900\"}".getBytes(StandardCharsets.UTF_8);

    private final HmacSigner signer = new HmacSigner("segredo-de-teste", CLOCK, Duration.ofSeconds(300));

    @Test
    void vetorConhecidoDoRfc4231() {
        // RFC 4231, caso 2: key "Jefe", data "what do ya want for nothing?"
        HmacSigner jefe = new HmacSigner("Jefe", CLOCK, Duration.ofSeconds(300));
        String esperado = Base64.getEncoder().encodeToString(HexFormat.of()
                .parseHex("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843"));

        assertThat(jefe.assinarOperacao("what do ya want for nothing?")).isEqualTo(esperado);
    }

    @Test
    void sha256DeCorpoVazioENuloEOHashDaStringVazia() {
        String vazio = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
        assertThat(HmacSigner.sha256Hex(new byte[0])).isEqualTo(vazio);
        assertThat(HmacSigner.sha256Hex(null)).isEqualTo(vazio);
    }

    @Test
    void requisicaoAssinadaVerificaEComCorpoAdulteradoFalha() {
        String ts = String.valueOf(AGORA);
        String assinatura = signer.assinarRequisicao("POST", "/operacoes-portabilidade", ts, "chave-1", CORPO);

        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade", ts, "chave-1", CORPO, assinatura))
                .isTrue();
        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade", ts, "chave-1",
                "{\"beneficiarioId\":\"99999999999\"}".getBytes(StandardCharsets.UTF_8), assinatura)).isFalse();
        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade", ts, "chave-2", CORPO, assinatura))
                .isFalse();
        assertThat(signer.verificarRequisicao("POST", "/operacoes-portabilidade?x=1", ts, "chave-1", CORPO,
                assinatura)).isFalse();
    }

    @Test
    void idempotencyKeyNulaEAssinadaComoVazia() {
        String ts = String.valueOf(AGORA);
        assertThat(signer.assinarRequisicao("GET", "/convenios", ts, null, null))
                .isEqualTo(signer.assinarRequisicao("GET", "/convenios", ts, "", new byte[0]));
    }

    @Test
    void respostaEAmarradaAAssinaturaDaRequisicaoEAoCorpo() {
        String ts = String.valueOf(AGORA);
        String assinatura = signer.assinarResposta(202, ts, "assinatura-da-req", CORPO);

        assertThat(signer.verificarResposta(202, ts, "assinatura-da-req", CORPO, assinatura)).isTrue();
        assertThat(signer.verificarResposta(202, ts, "outra-req", CORPO, assinatura)).isFalse();
        assertThat(signer.verificarResposta(200, ts, "assinatura-da-req", CORPO, assinatura)).isFalse();
        assertThat(signer.verificarResposta(202, ts, "assinatura-da-req", "{}".getBytes(StandardCharsets.UTF_8),
                assinatura)).isFalse();
    }

    @Test
    void respostaComAssinaturaDaRequisicaoNulaEAssinadaComoVazia() {
        String ts = String.valueOf(AGORA);
        assertThat(signer.assinarResposta(401, ts, null, CORPO)).isEqualTo(signer.assinarResposta(401, ts, "", CORPO));
    }

    @ParameterizedTest(name = "assinatura recebida \"{0}\"")
    @ValueSource(strings = {"", "não-é-base64!", "AAAA"})
    void assinaturaRecebidaInvalidaNaoVerifica(String recebida) {
        assertThat(signer.verificarResposta(200, String.valueOf(AGORA), "", CORPO, recebida)).isFalse();
        assertThat(signer.verificarOperacao("x", recebida)).isFalse();
    }

    @Test
    void assinaturaRecebidaNulaNaoVerifica() {
        assertThat(signer.verificarResposta(200, String.valueOf(AGORA), "", CORPO, null)).isFalse();
    }

    @Test
    void janelaDeTimestampDeTrezentosSegundos() {
        assertThat(signer.timestampDentroDaJanela(String.valueOf(AGORA))).isTrue();
        assertThat(signer.timestampDentroDaJanela(String.valueOf(AGORA - 300))).isTrue();
        assertThat(signer.timestampDentroDaJanela(String.valueOf(AGORA + 300))).isTrue();
        assertThat(signer.timestampDentroDaJanela(String.valueOf(AGORA - 301))).isFalse();
        assertThat(signer.timestampDentroDaJanela(String.valueOf(AGORA + 301))).isFalse();
        assertThat(signer.timestampDentroDaJanela("abc")).isFalse();
        assertThat(signer.timestampDentroDaJanela("")).isFalse();
        assertThat(signer.timestampDentroDaJanela(null)).isFalse();
    }

    @Test
    void requisicaoComTimestampForaDaJanelaNaoVerifica() {
        String velho = String.valueOf(AGORA - 301);
        String assinatura = signer.assinarRequisicao("GET", "/convenios", velho, null, null);

        assertThat(signer.verificarRequisicao("GET", "/convenios", velho, null, null, assinatura)).isFalse();
    }

    @Test
    void stringCanonicaOrdenaAsParcelas() {
        assertThat(HmacSigner.stringCanonicaOperacao("123", List.of("PAR-2", "PAR-10", "PAR-1"), "CRED", "341",
                "1234", "56789-0")).isEqualTo("123|PAR-1,PAR-10,PAR-2|CRED|341|1234|56789-0");
    }

    @Test
    void secretVazioERecusado() {
        assertThatThrownBy(() -> new HmacSigner("", CLOCK, Duration.ofSeconds(300)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void comparacaoEmTempoConstanteUsaMessageDigestIsEqual() {
        JavaClasses importadas = new ClassFileImporter().importClasses(HmacSigner.class);

        classes().that().haveFullyQualifiedName(HmacSigner.class.getName())
                .should().callMethod(MessageDigest.class, "isEqual", byte[].class, byte[].class)
                .check(importadas);
    }
}
