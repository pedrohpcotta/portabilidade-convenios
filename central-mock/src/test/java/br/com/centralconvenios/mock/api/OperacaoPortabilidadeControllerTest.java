package br.com.centralconvenios.mock.api;

import static br.com.centralconvenios.mock.support.OperacaoTeste.beneficiarioUnico;
import static br.com.centralconvenios.mock.support.OperacaoTeste.codigo;
import static br.com.centralconvenios.mock.support.OperacaoTeste.corpo;
import static br.com.centralconvenios.mock.support.OperacaoTeste.corpoValido;
import static br.com.centralconvenios.mock.support.OperacaoTeste.protocolo;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.centralconvenios.mock.support.AssinaturaTeste;
import br.com.centralconvenios.mock.support.OperacaoTeste;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** M-02 (idempotência) e M-06 (assinatura da operação) — 04 §3, D11. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OperacaoPortabilidadeControllerTest {

    @Autowired
    private MockMvc mvc;

    private OperacaoTeste api;
    private String beneficiario;
    private List<String> parcelas;

    @BeforeEach
    void preparar() throws Exception {
        api = new OperacaoTeste(mvc);
        beneficiario = beneficiarioUnico("BEN");
        parcelas = api.prepararParcelasAbertas(beneficiario, 2);
    }

    private static String chave() {
        return UUID.randomUUID().toString();
    }

    @Test
    void deveAceitarOperacaoCom202EProtocoloEReservarAsParcelas() throws Exception {
        MockHttpServletResponse resposta = api.enviar(chave(), corpoValido(beneficiario, parcelas));

        assertThat(resposta.getStatus()).isEqualTo(202);
        assertThat(protocolo(resposta)).startsWith("PROT-");
        assertThat(resposta.getHeader("Idempotent-Replayed")).isNull();
        for (String parcela : parcelas) {
            assertThat(api.statusDaParcela(beneficiario, parcela)).isEqualTo("EM_PORTABILIDADE");
        }
    }

    @Test
    void deveDevolverOMesmoProtocoloNoReplayComHeaderIdempotentReplayed() throws Exception {
        String chave = chave();
        String primeiro = protocolo(api.enviar(chave, corpoValido(beneficiario, parcelas)));

        MockHttpServletResponse replay = api.enviar(chave, corpoValido(beneficiario, parcelas));

        assertThat(replay.getStatus()).isEqualTo(202);
        assertThat(protocolo(replay)).isEqualTo(primeiro);
        assertThat(replay.getHeader("Idempotent-Replayed")).isEqualTo("true");
    }

    @Test
    void deveTratarComoReplayMesmoComAsParcelasEmOutraOrdem() throws Exception {
        String chave = chave();
        String primeiro = protocolo(api.enviar(chave, corpoValido(beneficiario, parcelas)));

        MockHttpServletResponse replay = api.enviar(chave, corpoValido(beneficiario, parcelas.reversed()));

        assertThat(replay.getStatus()).isEqualTo(202);
        assertThat(protocolo(replay)).isEqualTo(primeiro);
    }

    @Test
    void deveRejeitarMesmaChaveComCorpoDiferente() throws Exception {
        String chave = chave();
        api.enviar(chave, corpoValido(beneficiario, parcelas));

        MockHttpServletResponse outro = api.enviar(chave, corpoValido(beneficiario, parcelas.subList(0, 1)));

        assertThat(outro.getStatus()).isEqualTo(422);
        assertThat(codigo(outro)).isEqualTo("IDEMPOTENCY_KEY_REUTILIZADA");
    }

    @Test
    void deveExigirIdempotencyKey() throws Exception {
        MockHttpServletResponse resposta = mvc.perform(
                AssinaturaTeste.post("/operacoes-portabilidade", corpoValido(beneficiario, parcelas)))
                .andReturn().getResponse();

        assertThat(resposta.getStatus()).isEqualTo(400);
        assertThat(codigo(resposta)).isEqualTo("IDEMPOTENCY_KEY_OBRIGATORIA");
    }

    @Test
    void deveRejeitarAssinaturaDaOperacaoInvalidaSemReservarParcelas() throws Exception {
        String assinaturaDeOutraConta = OperacaoTeste.assinatura(beneficiario, parcelas, "11111-1");

        MockHttpServletResponse resposta = api.enviar(chave(),
                corpo(beneficiario, parcelas, OperacaoTeste.CONTA, assinaturaDeOutraConta));

        assertThat(resposta.getStatus()).isEqualTo(422);
        assertThat(codigo(resposta)).isEqualTo("ASSINATURA_OPERACAO_INVALIDA");
        assertThat(api.statusDaParcela(beneficiario, parcelas.getFirst())).isEqualTo("ABERTA");
    }

    @Test
    void naoDeveRegistrarAChaveDeUmaRequisicaoRecusada() throws Exception {
        String chave = chave();
        api.enviar(chave, corpo(beneficiario, parcelas, OperacaoTeste.CONTA, "YXNzaW5hdHVyYS1lcnJhZGE="));

        MockHttpServletResponse valida = api.enviar(chave, corpoValido(beneficiario, parcelas));

        assertThat(valida.getStatus()).isEqualTo(202);
        assertThat(valida.getHeader("Idempotent-Replayed")).isNull();
    }

    @Test
    void deveResponder403QuandoBeneficiarioNaoTemAutorizacao() throws Exception {
        String semAutorizacao = beneficiarioUnico("SEM");

        MockHttpServletResponse resposta = api.enviar(chave(), corpoValido(semAutorizacao, parcelas));

        assertThat(resposta.getStatus()).isEqualTo(403);
        assertThat(codigo(resposta)).isEqualTo("AUTORIZACAO_NAO_ENCONTRADA");
    }

    @Test
    void deveRecusarParcelaJaEmPortabilidadeComOutraChave() throws Exception {
        api.enviar(chave(), corpoValido(beneficiario, parcelas));

        MockHttpServletResponse segunda = api.enviar(chave(), corpoValido(beneficiario, parcelas.subList(0, 1)));

        assertThat(segunda.getStatus()).isEqualTo(422);
        assertThat(codigo(segunda)).isEqualTo("PARCELA_INDISPONIVEL");
    }

    @Test
    void deveRecusarParcelaDeOutroBeneficiario() throws Exception {
        String outro = beneficiarioUnico("OUT");
        List<String> parcelasDoOutro = api.prepararParcelasAbertas(outro, 1);

        MockHttpServletResponse resposta = api.enviar(chave(), corpoValido(beneficiario, parcelasDoOutro));

        assertThat(resposta.getStatus()).isEqualTo(422);
        assertThat(codigo(resposta)).isEqualTo("PARCELA_INDISPONIVEL");
        assertThat(api.statusDaParcela(outro, parcelasDoOutro.getFirst())).isEqualTo("ABERTA");
    }

    @Test
    void deveRecusarParcelaInexistenteSemReservarAsDemais() throws Exception {
        List<String> comInexistente = List.of(parcelas.getFirst(), "PAR-inexistente");

        MockHttpServletResponse resposta = api.enviar(chave(), corpoValido(beneficiario, comInexistente));

        assertThat(resposta.getStatus()).isEqualTo(422);
        assertThat(codigo(resposta)).isEqualTo("PARCELA_INDISPONIVEL");
        assertThat(api.statusDaParcela(beneficiario, parcelas.getFirst())).isEqualTo("ABERTA");
    }

    @Test
    void deveRecusarListaDeParcelasVaziaOuRepetida() throws Exception {
        MockHttpServletResponse vazia = api.enviar(chave(), corpoValido(beneficiario, List.of()));
        String repetida = parcelas.getFirst();
        MockHttpServletResponse duplicada = api.enviar(chave(), corpoValido(beneficiario, List.of(repetida, repetida)));

        assertThat(vazia.getStatus()).isEqualTo(400);
        assertThat(codigo(vazia)).isEqualTo("DADOS_INVALIDOS");
        assertThat(duplicada.getStatus()).isEqualTo(400);
        assertThat(codigo(duplicada)).isEqualTo("DADOS_INVALIDOS");
    }
}
