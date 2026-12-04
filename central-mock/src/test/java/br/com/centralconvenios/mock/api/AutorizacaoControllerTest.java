package br.com.centralconvenios.mock.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.centralconvenios.mock.support.AssinaturaTeste;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Convênios fixos e opt-in idempotente na Central (04 §1, apoio ao RF-01). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AutorizacaoControllerTest {

    @Autowired
    private MockMvc mvc;

    private static String beneficiarioUnico() {
        return "BEN-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static String corpo(String beneficiarioId, String convenioId) {
        return "{\"beneficiarioId\":\"" + beneficiarioId + "\",\"convenioId\":\"" + convenioId + "\"}";
    }

    @Test
    void deveListarOsQuatroConveniosFixos() throws Exception {
        mvc.perform(AssinaturaTeste.get("/convenios"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].convenioId").value("CONV-001"))
                .andExpect(jsonPath("$[0].nome").value("Governo do Estado — Servidores"))
                .andExpect(jsonPath("$[3].convenioId").value("CONV-004"));
    }

    @Test
    void deveCriarAutorizacaoCom201() throws Exception {
        String beneficiario = beneficiarioUnico();

        mvc.perform(AssinaturaTeste.post("/autorizacoes", corpo(beneficiario, "CONV-001")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.autorizacaoId").value(org.hamcrest.Matchers.startsWith("AUT-")))
                .andExpect(jsonPath("$.beneficiarioId").value(beneficiario))
                .andExpect(jsonPath("$.convenioId").value("CONV-001"))
                .andExpect(jsonPath("$.criadaEm").value(org.hamcrest.Matchers.endsWith("Z")));
    }

    @Test
    void deveDevolverAMesmaAutorizacaoQuandoOParSeRepete() throws Exception {
        String beneficiario = beneficiarioUnico();

        String primeira = mvc.perform(AssinaturaTeste.post("/autorizacoes", corpo(beneficiario, "CONV-002")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String segunda = mvc.perform(AssinaturaTeste.post("/autorizacoes", corpo(beneficiario, "CONV-002")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        String idPrimeira = JsonPath.read(primeira, "$.autorizacaoId");
        String idSegunda = JsonPath.read(segunda, "$.autorizacaoId");
        assertThat(idSegunda).isEqualTo(idPrimeira);
    }

    @Test
    void deveResponder404QuandoConvenioNaoExiste() throws Exception {
        mvc.perform(AssinaturaTeste.post("/autorizacoes", corpo(beneficiarioUnico(), "CONV-999")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("CONVENIO_NAO_ENCONTRADO"));
    }

    @Test
    void deveResponder400QuandoFaltaCampo() throws Exception {
        mvc.perform(AssinaturaTeste.post("/autorizacoes", "{\"convenioId\":\"CONV-001\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DADOS_INVALIDOS"))
                .andExpect(jsonPath("$.mensagem").value(org.hamcrest.Matchers.containsString("beneficiarioId")));
    }
}
