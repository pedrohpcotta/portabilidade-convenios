package br.com.centralconvenios.mock.api;

import static br.com.centralconvenios.mock.support.OperacaoTeste.beneficiarioUnico;
import static br.com.centralconvenios.mock.support.OperacaoTeste.codigo;
import static br.com.centralconvenios.mock.support.OperacaoTeste.corpoValido;
import static br.com.centralconvenios.mock.support.OperacaoTeste.protocolo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.centralconvenios.mock.simulation.SimulacaoProperties;
import br.com.centralconvenios.mock.simulation.SimulacaoService;
import br.com.centralconvenios.mock.support.MutableClock;
import br.com.centralconvenios.mock.support.MutableClockConfig;
import br.com.centralconvenios.mock.support.OperacaoTeste;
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

/** M-03 — ciclo assíncrono: 202 → 204 + Retry-After → (após a latência) 200 com o resultado. D10. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(MutableClockConfig.class)
class OperacaoStatusTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private SimulacaoService simulacao;

    private OperacaoTeste api;
    private String beneficiario;
    private List<String> parcelas;

    @BeforeEach
    void preparar() throws Exception {
        api = new OperacaoTeste(mvc);
        beneficiario = beneficiarioUnico("BEN");
        parcelas = api.prepararParcelasAbertas(beneficiario, 2);
    }

    @AfterEach
    void restaurar() {
        simulacao.restaurarPadrao();
    }

    private void configurar(double taxaRejeicao, long latenciaMinMs, long latenciaMaxMs) {
        SimulacaoProperties atual = simulacao.config();
        simulacao.atualizar(new SimulacaoProperties(false, atual.taxaIndisponibilidade(), atual.taxaTimeout(),
                atual.taxaTimeoutAposProcessar(), atual.taxaRespostaInvalida(), taxaRejeicao, latenciaMinMs,
                latenciaMaxMs, atual.duracaoTimeout()));
    }

    private String enviar() throws Exception {
        MockHttpServletResponse resposta = api.enviar(UUID.randomUUID().toString(), corpoValido(beneficiario, parcelas));
        assertThat(resposta.getStatus()).isEqualTo(202);
        return protocolo(resposta);
    }

    @Test
    void deveResponder204ComRetryAfterEntre1e5EnquantoPendente() throws Exception {
        String protocolo = enviar();

        MockHttpServletResponse resposta = api.consultar(protocolo);

        assertThat(resposta.getStatus()).isEqualTo(204);
        assertThat(resposta.getContentAsByteArray()).isEmpty();
        assertThat(Integer.parseInt(resposta.getHeader("Retry-After"))).isBetween(1, 5);
    }

    @Test
    void deveCalcularRetryAfterPeloTempoRestanteLimitadoA1e5() throws Exception {
        configurar(0.0, 2_500, 2_500);
        String protocolo = enviar();
        assertThat(api.consultar(protocolo).getHeader("Retry-After")).isEqualTo("3");

        clock.avancar(Duration.ofMillis(1_000));
        assertThat(api.consultar(protocolo).getHeader("Retry-After")).isEqualTo("2");

        configurar(0.0, 60_000, 60_000);
        String lento = enviarComOutroBeneficiario();
        assertThat(api.consultar(lento).getHeader("Retry-After")).isEqualTo("5");
    }

    private String enviarComOutroBeneficiario() throws Exception {
        String outro = beneficiarioUnico("BEN");
        List<String> outrasParcelas = api.prepararParcelasAbertas(outro, 1);
        MockHttpServletResponse resposta = api.enviar(UUID.randomUUID().toString(), corpoValido(outro, outrasParcelas));
        return protocolo(resposta);
    }

    @Test
    void deveConfirmarAposALatenciaEPortarAsParcelasParaOCessionario() throws Exception {
        configurar(0.0, 3_000, 3_000);
        String protocolo = enviar();

        clock.avancar(Duration.ofSeconds(4));

        await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(api.consultar(protocolo).getStatus()).isEqualTo(200));
        String corpo = api.consultar(protocolo).getContentAsString();
        assertThat((String) JsonPath.read(corpo, "$.protocolo")).isEqualTo(protocolo);
        assertThat((String) JsonPath.read(corpo, "$.status")).isEqualTo("CONFIRMADA");
        assertThat((Object) JsonPath.read(corpo, "$.motivoRejeicao")).isNull();
        for (String parcela : parcelas) {
            assertThat(api.statusDaParcela(beneficiario, parcela)).isEqualTo("PORTADA");
            assertThat(api.credorDaParcela(beneficiario, parcela)).isEqualTo(OperacaoTeste.CREDOR);
        }
    }

    @Test
    void deveRejeitarAposALatenciaELiberarAsParcelas() throws Exception {
        configurar(1.0, 3_000, 3_000);
        String protocolo = enviar();

        clock.avancar(Duration.ofSeconds(4));

        await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(api.consultar(protocolo).getStatus()).isEqualTo(200));
        String corpo = api.consultar(protocolo).getContentAsString();
        assertThat((String) JsonPath.read(corpo, "$.status")).isEqualTo("REJEITADA");
        assertThat((String) JsonPath.read(corpo, "$.motivoRejeicao")).isIn(
                "MARGEM_CONSIGNAVEL_INSUFICIENTE", "PARCELA_LIQUIDADA_PELO_CEDENTE",
                "DIVERGENCIA_DADOS_BANCARIOS", "CEDENTE_NAO_ANUIU");
        for (String parcela : parcelas) {
            assertThat(api.statusDaParcela(beneficiario, parcela)).isEqualTo("ABERTA");
        }
    }

    @Test
    void naoDeveFinalizarAntesDaLatencia() throws Exception {
        configurar(0.0, 3_000, 3_000);
        String protocolo = enviar();

        clock.avancar(Duration.ofMillis(2_900));

        assertThat(api.consultar(protocolo).getStatus()).isEqualTo(204);
        assertThat(api.statusDaParcela(beneficiario, parcelas.getFirst())).isEqualTo("EM_PORTABILIDADE");
    }

    @Test
    void deveResponder404ParaProtocoloDesconhecido() throws Exception {
        MockHttpServletResponse resposta = api.consultar("PROT-desconhecido");

        assertThat(resposta.getStatus()).isEqualTo(404);
        assertThat(codigo(resposta)).isEqualTo("PROTOCOLO_NAO_ENCONTRADO");
    }
}
