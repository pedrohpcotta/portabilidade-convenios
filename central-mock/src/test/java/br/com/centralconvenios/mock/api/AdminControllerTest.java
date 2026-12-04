package br.com.centralconvenios.mock.api;

import static br.com.centralconvenios.mock.support.AssinaturaTeste.respostaAssinadaCorretamente;
import static br.com.centralconvenios.mock.support.OperacaoTeste.beneficiarioUnico;
import static br.com.centralconvenios.mock.support.OperacaoTeste.corpoValido;
import static br.com.centralconvenios.mock.support.OperacaoTeste.protocolo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.centralconvenios.mock.simulation.SimulacaoService;
import br.com.centralconvenios.mock.support.AssinaturaTeste;
import br.com.centralconvenios.mock.support.OperacaoTeste;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** [ext] Admin da simulação (04): GET/PUT/reset, sem HMAC. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SimulacaoService simulacao;

    @AfterEach
    void restaurar() {
        simulacao.restaurarPadrao();
    }

    private static String config(boolean habilitada, double indisponibilidade, double rejeicao, long latMin,
                                 long latMax) {
        return """
                {"habilitada":%s,"taxaIndisponibilidade":%s,"taxaTimeout":0.0,"taxaTimeoutAposProcessar":0.0,
                 "taxaRespostaInvalida":0.0,"taxaRejeicao":%s,"latenciaMinMs":%d,"latenciaMaxMs":%d,
                 "duracaoTimeout":"PT5S"}""".formatted(habilitada, indisponibilidade, rejeicao, latMin, latMax);
    }

    @Test
    void deveConsultarAConfiguracaoAtualSemHmacComRespostaAssinada() throws Exception {
        MockHttpServletResponse resposta = mvc.perform(get("/admin/simulacao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habilitada").value(false))
                .andExpect(jsonPath("$.taxaIndisponibilidade").value(0.10))
                .andExpect(jsonPath("$.latenciaMinMs").value(3000))
                .andExpect(jsonPath("$.duracaoTimeout").value("PT5S"))
                .andExpect(jsonPath("$.latenciaCoerente").doesNotExist())
                .andReturn().getResponse();

        assertThat(respostaAssinadaCorretamente(resposta, "")).isTrue();
    }

    @Test
    void deveAlterarAConfiguracaoEOComportamentoEmRuntime() throws Exception {
        String beneficiario = beneficiarioUnico("BEN");
        new OperacaoTeste(mvc).autorizar(beneficiario, "CONV-001");

        mvc.perform(put("/admin/simulacao").contentType(MediaType.APPLICATION_JSON)
                        .content(config(true, 1.0, 0.0, 100, 200)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habilitada").value(true))
                .andExpect(jsonPath("$.taxaIndisponibilidade").value(1.0));

        assertThat(simulacao.config().latenciaMaxMs()).isEqualTo(200);
        mvc.perform(AssinaturaTeste.get("/beneficiarios/" + beneficiario + "/agenda"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.codigo").value("CENTRAL_INDISPONIVEL"));
    }

    @Test
    void deveRecusarConfiguracaoInvalida() throws Exception {
        for (String invalida : List.of(
                config(true, 1.5, 0.0, 100, 200),
                config(true, 0.1, 0.0, 300, 200),
                config(true, 0.1, -0.1, 100, 200),
                "{\"habilitada\":true}")) {
            mvc.perform(put("/admin/simulacao").contentType(MediaType.APPLICATION_JSON).content(invalida))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.codigo").value("DADOS_INVALIDOS"));
        }
        assertThat(simulacao.config().habilitada()).isFalse();
    }

    @Test
    void deveRecusarSomaDasTaxasDeFalhaAcimaDe1() throws Exception {
        String soma = """
                {"habilitada":true,"taxaIndisponibilidade":0.6,"taxaTimeout":0.3,"taxaTimeoutAposProcessar":0.1,
                 "taxaRespostaInvalida":0.1,"taxaRejeicao":0.0,"latenciaMinMs":1,"latenciaMaxMs":2,
                 "duracaoTimeout":"PT5S"}""";
        String exatamenteUm = soma.replace("\"taxaRespostaInvalida\":0.1", "\"taxaRespostaInvalida\":0.0");

        mvc.perform(put("/admin/simulacao").contentType(MediaType.APPLICATION_JSON).content(soma))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/admin/simulacao").contentType(MediaType.APPLICATION_JSON).content(exatamenteUm))
                .andExpect(status().isOk());
    }

    @Test
    void deveLimparOEstadoERestaurarOPadraoNoReset() throws Exception {
        OperacaoTeste api = new OperacaoTeste(mvc);
        String beneficiario = beneficiarioUnico("BEN");
        List<String> parcelas = api.prepararParcelasAbertas(beneficiario, 1);
        String protocolo = protocolo(api.enviar(UUID.randomUUID().toString(), corpoValido(beneficiario, parcelas)));
        mvc.perform(put("/admin/simulacao").contentType(MediaType.APPLICATION_JSON)
                .content(config(true, 0.5, 0.5, 100, 200))).andExpect(status().isOk());

        mvc.perform(post("/admin/simulacao/reset"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.habilitada").value(false))
                .andExpect(jsonPath("$.taxaIndisponibilidade").value(0.10));

        assertThat(api.consultar(protocolo).getStatus()).isEqualTo(404);
        mvc.perform(AssinaturaTeste.get("/beneficiarios/" + beneficiario + "/agenda"))
                .andExpect(status().isForbidden());
    }
}
