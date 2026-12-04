package br.com.centralconvenios.mock.simulation;

import static br.com.centralconvenios.mock.support.AssinaturaTeste.respostaAssinadaCorretamente;
import static br.com.centralconvenios.mock.support.OperacaoTeste.beneficiarioUnico;
import static br.com.centralconvenios.mock.support.OperacaoTeste.codigo;
import static br.com.centralconvenios.mock.support.OperacaoTeste.corpoValido;
import static br.com.centralconvenios.mock.support.OperacaoTeste.protocolo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.centralconvenios.mock.store.OperacaoStore;
import br.com.centralconvenios.mock.support.AssinaturaTeste;
import br.com.centralconvenios.mock.support.OperacaoTeste;
import br.com.centralconvenios.mock.support.PausadorDeTeste;
import br.com.centralconvenios.mock.support.RandomFixo;
import br.com.centralconvenios.mock.support.SimulacaoTesteConfig;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Efeito HTTP de cada falha aleatória (04 §Falhas aleatórias, D9). As falhas SÃO o objeto deste teste:
 * a simulação é habilitada aqui e o sorteio é controlado pelo {@link RandomFixo}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(SimulacaoTesteConfig.class)
class FalhasAleatoriasTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RandomFixo random;

    @Autowired
    private PausadorDeTeste pausador;

    @Autowired
    private SimulacaoService simulacao;

    @Autowired
    private OperacaoStore operacoes;

    private OperacaoTeste api;
    private String beneficiario;
    private List<String> parcelas;

    @BeforeEach
    void preparar() throws Exception {
        api = new OperacaoTeste(mvc);
        beneficiario = beneficiarioUnico("BEN");
        parcelas = api.prepararParcelasAbertas(beneficiario, 2);
        simulacao.atualizar(new SimulacaoProperties(true, 0.10, 0.05, 0.05, 0.03, 0.0, 3_000, 10_000,
                Duration.ofSeconds(5)));
    }

    @AfterEach
    void restaurar() {
        simulacao.restaurarPadrao();
        random.limpar();
        pausador.limpar();
    }

    private MockHttpServletResponse agendaComSorteio(double u) throws Exception {
        random.proximosDoubles(u);
        return mvc.perform(AssinaturaTeste.get("/beneficiarios/" + beneficiario + "/agenda")).andReturn().getResponse();
    }

    @Test
    void indisponibilidadeResponde503AssinadoNaAgenda() throws Exception {
        MockHttpServletRequestBuilder req = AssinaturaTeste.get("/beneficiarios/" + beneficiario + "/agenda");
        random.proximosDoubles(0.05);

        MockHttpServletResponse resposta = mvc.perform(req).andReturn().getResponse();

        assertThat(resposta.getStatus()).isEqualTo(503);
        assertThat(codigo(resposta)).isEqualTo("CENTRAL_INDISPONIVEL");
        assertThat(respostaAssinadaCorretamente(resposta, req.buildRequest(null).getHeader("X-Signature"))).isTrue();
    }

    @Test
    void timeoutPausaEResponde504SemProcessar() throws Exception {
        String chave = UUID.randomUUID().toString();
        random.proximosDoubles(0.12);

        MockHttpServletResponse resposta = api.enviar(chave, corpoValido(beneficiario, parcelas));

        assertThat(pausador.pausas()).containsExactly(Duration.ofSeconds(5));
        assertThat(resposta.getStatus()).isEqualTo(504);
        assertThat(codigo(resposta)).isEqualTo("CENTRAL_TIMEOUT");
        assertThat(operacoes.buscarPorChave(chave)).isEmpty();
        assertThat(api.statusDaParcela(beneficiario, parcelas.getFirst())).isEqualTo("ABERTA");
    }

    @Test
    void timeoutAposProcessarGravaAOperacaoEPausa() throws Exception {
        String chave = UUID.randomUUID().toString();
        random.proximosDoubles(0.17);

        MockHttpServletResponse resposta = api.enviar(chave, corpoValido(beneficiario, parcelas));

        assertThat(pausador.pausas()).containsExactly(Duration.ofSeconds(5));
        assertThat(resposta.getStatus()).isEqualTo(202);
        assertThat(operacoes.buscarPorChave(chave)).isPresent();
        assertThat(api.statusDaParcela(beneficiario, parcelas.getFirst())).isEqualTo("EM_PORTABILIDADE");
    }

    /**
     * I3 (variante corpo truncado, revisada no Checkpoint 2): o POST processa normalmente e só o corpo da resposta
     * sai truncado (status real e assinatura válida sobre os bytes truncados); o retry recebe o protocolo real.
     */
    @Test
    void respostaComCorpoTruncadoNoEnvioProcessaEORetryRecebeOProtocoloVerdadeiro() throws Exception {
        String chave = UUID.randomUUID().toString();
        String corpo = corpoValido(beneficiario, parcelas);
        random.proximoBoolean(true);
        random.proximosDoubles(0.21);
        MockHttpServletRequestBuilder req = AssinaturaTeste.post("/operacoes-portabilidade", chave, corpo);

        MockHttpServletResponse primeira = mvc.perform(req).andReturn().getResponse();

        assertThat(primeira.getStatus()).isEqualTo(202);
        assertThat(primeira.getContentAsString()).startsWith("{").doesNotEndWith("}");
        assertThatThrownBy(() -> JsonPath.parse(primeira.getContentAsString()).read("$.protocolo"))
                .isInstanceOf(RuntimeException.class);
        assertThat(respostaAssinadaCorretamente(primeira, req.buildRequest(null).getHeader("X-Signature"))).isTrue();
        assertThat(operacoes.buscarPorChave(chave)).isPresent();
        String protocoloReal = operacoes.buscarPorChave(chave).orElseThrow().protocolo();
        assertThat(api.statusDaParcela(beneficiario, parcelas.getFirst())).isEqualTo("EM_PORTABILIDADE");

        MockHttpServletResponse retry = api.enviar(chave, corpo);

        assertThat(retry.getStatus()).isEqualTo(202);
        assertThat(retry.getHeader("Idempotent-Replayed")).isEqualTo("true");
        assertThat(protocolo(retry)).isEqualTo(protocoloReal);
    }

    @Test
    void respostaComCorpoTruncadoNaAgendaDevolveJsonQuebrado() throws Exception {
        random.proximoBoolean(true);
        random.proximosDoubles(0.16);

        MockHttpServletResponse resposta = agendaComSorteio(0.16);

        assertThat(resposta.getStatus()).isEqualTo(200);
        assertThatThrownBy(() -> JsonPath.parse(resposta.getContentAsString()).read("$[0].parcelaId"))
                .isInstanceOf(RuntimeException.class);
    }

    /** I3 (revisada no Checkpoint 1): assinatura errada no POST processa normalmente; só a resposta é corrompida. */
    @Test
    void respostaComAssinaturaErradaNoEnvioProcessaEORetryRecebeOProtocoloVerdadeiro() throws Exception {
        String chave = UUID.randomUUID().toString();
        String corpo = corpoValido(beneficiario, parcelas);
        random.proximoBoolean(false);
        random.proximosDoubles(0.21);
        MockHttpServletRequestBuilder req = AssinaturaTeste.post("/operacoes-portabilidade", chave, corpo);

        MockHttpServletResponse primeira = mvc.perform(req).andReturn().getResponse();

        assertThat(primeira.getStatus()).isEqualTo(202);
        assertThat(respostaAssinadaCorretamente(primeira, req.buildRequest(null).getHeader("X-Signature"))).isFalse();
        assertThat(operacoes.buscarPorChave(chave)).isPresent();
        String protocoloReal = operacoes.buscarPorChave(chave).orElseThrow().protocolo();
        assertThat(protocolo(primeira)).isEqualTo(protocoloReal);
        assertThat(api.statusDaParcela(beneficiario, parcelas.getFirst())).isEqualTo("EM_PORTABILIDADE");

        MockHttpServletRequestBuilder retryReq = AssinaturaTeste.post("/operacoes-portabilidade", chave, corpo);
        MockHttpServletResponse retry = mvc.perform(retryReq).andReturn().getResponse();

        assertThat(retry.getStatus()).isEqualTo(202);
        assertThat(retry.getHeader("Idempotent-Replayed")).isEqualTo("true");
        assertThat(protocolo(retry)).isEqualTo(protocoloReal);
        assertThat(respostaAssinadaCorretamente(retry, retryReq.buildRequest(null).getHeader("X-Signature"))).isTrue();
    }

    @Test
    void respostaInvalidaComAssinaturaErradaNaAgenda() throws Exception {
        MockHttpServletRequestBuilder req = AssinaturaTeste.get("/beneficiarios/" + beneficiario + "/agenda");
        random.proximoBoolean(false);
        random.proximosDoubles(0.16);

        MockHttpServletResponse resposta = mvc.perform(req).andReturn().getResponse();

        assertThat(resposta.getStatus()).isEqualTo(200);
        assertThat(respostaAssinadaCorretamente(resposta, req.buildRequest(null).getHeader("X-Signature"))).isFalse();
    }

    @Test
    void semFalhaSorteadaAAgendaRespondeNormalmente() throws Exception {
        assertThat(agendaComSorteio(0.50).getStatus()).isEqualTo(200);
    }

    @Test
    void consultaDeStatusTambemSofreFalhas() throws Exception {
        String protocolo = protocolo(api.enviar(UUID.randomUUID().toString(), corpoValido(beneficiario, parcelas)));
        random.proximosDoubles(0.05);

        MockHttpServletResponse resposta = api.consultar(protocolo);

        assertThat(resposta.getStatus()).isEqualTo(503);
    }

    @Test
    void conveniosEAutorizacoesNuncaSofremFalhaAleatoria() throws Exception {
        random.proximosDoubles(0.0, 0.0);

        assertThat(mvc.perform(AssinaturaTeste.get("/convenios")).andReturn().getResponse().getStatus())
                .isEqualTo(200);
        api.autorizar(beneficiarioUnico("BEN"), "CONV-001");
    }
}
