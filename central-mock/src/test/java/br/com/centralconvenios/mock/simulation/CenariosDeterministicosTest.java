package br.com.centralconvenios.mock.simulation;

import static br.com.centralconvenios.mock.support.AssinaturaTeste.respostaAssinadaCorretamente;
import static br.com.centralconvenios.mock.support.OperacaoTeste.beneficiarioUnico;
import static br.com.centralconvenios.mock.support.OperacaoTeste.codigo;
import static br.com.centralconvenios.mock.support.OperacaoTeste.corpoValido;
import static br.com.centralconvenios.mock.support.OperacaoTeste.protocolo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.centralconvenios.mock.store.OperacaoStore;
import br.com.centralconvenios.mock.support.AssinaturaTeste;
import br.com.centralconvenios.mock.support.MutableClock;
import br.com.centralconvenios.mock.support.OperacaoTeste;
import br.com.centralconvenios.mock.support.PausadorDeTeste;
import br.com.centralconvenios.mock.support.SimulacaoTesteConfig;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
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

/** M-04 — cenários determinísticos por prefixo (04, D12). Falhas aleatórias desligadas (perfil test). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(SimulacaoTesteConfig.class)
class CenariosDeterministicosTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private PausadorDeTeste pausador;

    @Autowired
    private OperacaoStore operacoes;

    private OperacaoTeste api;

    @BeforeEach
    void preparar() {
        api = new OperacaoTeste(mvc);
    }

    @AfterEach
    void limpar() {
        pausador.limpar();
    }

    private record Envio(String beneficiario, List<String> parcelas, String chave, MockHttpServletResponse resposta) {
    }

    private Envio enviar(String prefixo) throws Exception {
        String beneficiario = beneficiarioUnico(prefixo);
        List<String> parcelas = api.prepararParcelasAbertas(beneficiario, 2);
        String chave = UUID.randomUUID().toString();
        return new Envio(beneficiario, parcelas, chave, api.enviar(chave, corpoValido(beneficiario, parcelas)));
    }

    private String aguardarResultado(String protocolo) {
        clock.avancar(Duration.ofSeconds(11));
        await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(api.consultar(protocolo).getStatus()).isEqualTo(200));
        try {
            return api.consultar(protocolo).getContentAsString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void rejSempreTerminaRejeitadaPorMargemConsignavel() throws Exception {
        Envio envio = enviar("REJ");
        assertThat(envio.resposta().getStatus()).isEqualTo(202);

        String resultado = aguardarResultado(protocolo(envio.resposta()));

        assertThat((String) JsonPath.read(resultado, "$.status")).isEqualTo("REJEITADA");
        assertThat((String) JsonPath.read(resultado, "$.motivoRejeicao")).isEqualTo("MARGEM_CONSIGNAVEL_INSUFICIENTE");
        assertThat(api.statusDaParcela(envio.beneficiario(), envio.parcelas().getFirst())).isEqualTo("ABERTA");
    }

    @Test
    void indispSempreResponde503NoEnvioSemReservarParcelas() throws Exception {
        Envio envio = enviar("INDISP");

        assertThat(envio.resposta().getStatus()).isEqualTo(503);
        assertThat(codigo(envio.resposta())).isEqualTo("CENTRAL_INDISPONIVEL");
        assertThat(api.statusDaParcela(envio.beneficiario(), envio.parcelas().getFirst())).isEqualTo("ABERTA");
        assertThat(operacoes.buscarPorChave(envio.chave())).isEmpty();
    }

    @Test
    void timeoutPausaDepoisDeProcessarEORetryRecebeOMesmoProtocolo() throws Exception {
        AtomicBoolean processadoAntesDaPausa = new AtomicBoolean();
        String beneficiario = beneficiarioUnico("TIMEOUT");
        List<String> parcelas = api.prepararParcelasAbertas(beneficiario, 2);
        String chave = UUID.randomUUID().toString();
        pausador.aoPausar(() -> processadoAntesDaPausa.set(operacoes.buscarPorChave(chave).isPresent()));

        MockHttpServletResponse primeira = api.enviar(chave, corpoValido(beneficiario, parcelas));
        MockHttpServletResponse retry = api.enviar(chave, corpoValido(beneficiario, parcelas));

        assertThat(pausador.pausas()).containsExactly(Duration.ofSeconds(5));
        assertThat(processadoAntesDaPausa).isTrue();
        assertThat(retry.getStatus()).isEqualTo(202);
        assertThat(retry.getHeader("Idempotent-Replayed")).isEqualTo("true");
        assertThat(protocolo(retry)).isEqualTo(protocolo(primeira));
    }

    @Test
    void recusaRespondeParcelaIndisponivelSemProcessar() throws Exception {
        Envio envio = enviar("RECUSA");

        assertThat(envio.resposta().getStatus()).isEqualTo(422);
        assertThat(codigo(envio.resposta())).isEqualTo("PARCELA_INDISPONIVEL");
        assertThat(api.statusDaParcela(envio.beneficiario(), envio.parcelas().getFirst())).isEqualTo("ABERTA");
    }

    @Test
    void invalidaDevolveDuasRespostasComAssinaturaErradaEDepoisACorreta() throws Exception {
        Envio envio = enviar("INVALIDA");
        String protocolo = protocolo(envio.resposta());

        assertThat(consultaComAssinaturaValida(protocolo)).isFalse();
        assertThat(consultaComAssinaturaValida(protocolo)).isFalse();
        assertThat(consultaComAssinaturaValida(protocolo)).isTrue();
        assertThat(consultaComAssinaturaValida(protocolo)).isTrue();
    }

    private boolean consultaComAssinaturaValida(String protocolo) throws Exception {
        MockHttpServletRequestBuilder req = AssinaturaTeste.get("/operacoes-portabilidade/" + protocolo);
        MockHttpServletResponse resposta = mvc.perform(req).andReturn().getResponse();
        return respostaAssinadaCorretamente(resposta, req.buildRequest(null).getHeader("X-Signature"));
    }

    @Test
    void lentoConfirmaSomenteApos60Segundos() throws Exception {
        Envio envio = enviar("LENTO");
        String protocolo = protocolo(envio.resposta());
        assertThat(api.consultar(protocolo).getHeader("Retry-After")).isEqualTo("5");

        clock.avancar(Duration.ofSeconds(59));
        assertThat(api.consultar(protocolo).getStatus()).isEqualTo(204);

        clock.avancar(Duration.ofSeconds(2));
        await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(api.consultar(protocolo).getStatus()).isEqualTo(200));
        assertThat((String) JsonPath.read(api.consultar(protocolo).getContentAsString(), "$.status"))
                .isEqualTo("CONFIRMADA");
    }
}
