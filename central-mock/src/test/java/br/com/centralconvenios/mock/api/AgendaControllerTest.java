package br.com.centralconvenios.mock.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.centralconvenios.mock.support.AssinaturaTeste;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** M-05 — agenda só dos convênios autorizados; 403 sem autorização. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AgendaControllerTest {

    @Autowired
    private MockMvc mvc;

    private String autorizar(String beneficiarioId, String convenioId) throws Exception {
        mvc.perform(AssinaturaTeste.post("/autorizacoes",
                        "{\"beneficiarioId\":\"" + beneficiarioId + "\",\"convenioId\":\"" + convenioId + "\"}"))
                .andExpect(status().isCreated());
        return beneficiarioId;
    }

    private String agenda(String beneficiarioId) throws Exception {
        return mvc.perform(AssinaturaTeste.get("/beneficiarios/" + beneficiarioId + "/agenda"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void deveResponder403SemAutorizacao() throws Exception {
        mvc.perform(AssinaturaTeste.get("/beneficiarios/SEM-AUT-" + UUID.randomUUID() + "/agenda"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("AUTORIZACAO_NAO_ENCONTRADA"));
    }

    @Test
    void deveDevolverSoParcelasDosConveniosAutorizados() throws Exception {
        String beneficiario = autorizar("BEN-" + UUID.randomUUID(), "CONV-001");

        List<String> convenios = JsonPath.read(agenda(beneficiario), "$[*].convenioId");
        assertThat(convenios).isNotEmpty().containsOnly("CONV-001");

        autorizar(beneficiario, "CONV-003");
        List<String> depois = JsonPath.read(agenda(beneficiario), "$[*].convenioId");
        assertThat(depois).contains("CONV-001", "CONV-003").doesNotContain("CONV-002", "CONV-004");
    }

    @Test
    void deveDevolverAMesmaAgendaEmConsultasRepetidasOrdenadaPorData() throws Exception {
        String beneficiario = autorizar("BEN-" + UUID.randomUUID(), "CONV-002");
        autorizar(beneficiario, "CONV-004");

        String primeira = agenda(beneficiario);
        assertThat(agenda(beneficiario)).isEqualTo(primeira);

        List<String> datas = JsonPath.read(primeira, "$[*].dataDesconto");
        assertThat(datas).isSorted();
        List<String> ids = JsonPath.read(primeira, "$[*].parcelaId");
        assertThat(ids).allMatch(id -> id.startsWith("PAR-")).doesNotHaveDuplicates();
    }
}
