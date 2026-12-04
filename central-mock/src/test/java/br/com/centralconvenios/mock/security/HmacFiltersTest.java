package br.com.centralconvenios.mock.security;

import static br.com.centralconvenios.mock.support.AssinaturaTeste.respostaAssinadaCorretamente;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.centralconvenios.mock.support.AssinaturaTeste;
import br.com.centralconvenios.mock.support.EcoController;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** M-01 — verificação HMAC da requisição e assinatura de toda resposta (inclusive erros e o 401, D5). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(EcoController.class)
class HmacFiltersTest {

    private static final String CORPO = "{\"beneficiarioId\":\"12345678900\"}";

    @Autowired
    private MockMvc mvc;

    private MockHttpServletResponse executar(MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req).andReturn().getResponse();
    }

    @Test
    void deveAceitarGetAssinadoComQueryEAssinarAResposta() throws Exception {
        MockHttpServletRequestBuilder req = AssinaturaTeste.get("/teste/eco?x=1");
        MockHttpServletResponse resp = mvc.perform(req)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.x").value("1"))
                .andReturn().getResponse();

        String assinaturaRequisicao = req.buildRequest(null).getHeader("X-Signature");
        assertThat(respostaAssinadaCorretamente(resp, assinaturaRequisicao)).isTrue();
    }

    @Test
    void deveAceitarPostAssinadoEEntregarOCorpoIntactoAoController() throws Exception {
        MockHttpServletRequestBuilder req = AssinaturaTeste.post("/teste/eco", "chave-1", CORPO);
        MockHttpServletResponse resp = executar(req);

        assertThat(resp.getStatus()).isEqualTo(200);
        assertThat(resp.getContentAsString()).isEqualTo(CORPO);
        assertThat(respostaAssinadaCorretamente(resp, req.buildRequest(null).getHeader("X-Signature"))).isTrue();
    }

    @Test
    void deveRejeitarCorpoAdulteradoCom401Assinado() throws Exception {
        String timestamp = AssinaturaTeste.agora();
        String assinaturaDoOriginal = AssinaturaTeste.signer().assinarRequisicao("POST", "/teste/eco", timestamp,
                null, CORPO.getBytes());
        MockHttpServletRequestBuilder req = post("/teste/eco")
                .header("X-Key-Id", AssinaturaTeste.KEY_ID)
                .header("X-Timestamp", timestamp)
                .header("X-Signature", assinaturaDoOriginal)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"beneficiarioId\":\"99999999999\"}");

        MockHttpServletResponse resp = executar(req);

        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(resp.getContentAsString()).contains("\"codigo\":\"ASSINATURA_INVALIDA\"");
        assertThat(respostaAssinadaCorretamente(resp, assinaturaDoOriginal)).isTrue();
    }

    @Test
    void deveRejeitarRequisicaoSemHeadersEAssinarO401ComStringVazia() throws Exception {
        MockHttpServletResponse resp = executar(get("/teste/eco"));

        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(resp.getContentAsString()).contains("ASSINATURA_INVALIDA");
        assertThat(respostaAssinadaCorretamente(resp, "")).isTrue();
    }

    @Test
    void deveRejeitarTimestampForaDaJanela() throws Exception {
        String velho = String.valueOf(Instant.now().getEpochSecond() - 301);
        MockHttpServletRequestBuilder req = AssinaturaTeste.assinada("GET", "/teste/eco", null, null, velho);

        MockHttpServletResponse resp = executar(req);

        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(respostaAssinadaCorretamente(resp, req.buildRequest(null).getHeader("X-Signature"))).isTrue();
    }

    @Test
    void deveRejeitarKeyIdDesconhecido() throws Exception {
        String ts = AssinaturaTeste.agora();
        String assinatura = AssinaturaTeste.signer().assinarRequisicao("GET", "/teste/eco", ts, null, null);
        MockHttpServletRequestBuilder desconhecida = get("/teste/eco")
                .header("X-Key-Id", "outra-chave")
                .header("X-Timestamp", ts)
                .header("X-Signature", assinatura);

        assertThat(executar(desconhecida).getStatus()).isEqualTo(401);
    }

    @Test
    void deveRejeitarAssinaturaFeitaParaOutroPath() throws Exception {
        String ts = AssinaturaTeste.agora();
        String assinatura = AssinaturaTeste.signer().assinarRequisicao("GET", "/teste/eco?x=1", ts, null, null);
        MockHttpServletRequestBuilder req = get("/teste/eco?x=2")
                .header("X-Key-Id", AssinaturaTeste.KEY_ID)
                .header("X-Timestamp", ts)
                .header("X-Signature", assinatura);

        assertThat(executar(req).getStatus()).isEqualTo(401);
    }

    @Test
    void deveAssinarRespostaDeRotaInexistente() throws Exception {
        MockHttpServletRequestBuilder req = AssinaturaTeste.get("/nao-existe");
        MockHttpServletResponse resp = executar(req);

        assertThat(resp.getStatus()).isEqualTo(404);
        assertThat(resp.getContentAsString()).contains("\"codigo\":\"RECURSO_NAO_ENCONTRADO\"");
        assertThat(respostaAssinadaCorretamente(resp, req.buildRequest(null).getHeader("X-Signature"))).isTrue();
    }

    @Test
    void deveAssinarRespostaDeCorpoMalformadoComDadosInvalidos() throws Exception {
        MockHttpServletRequestBuilder req = AssinaturaTeste.post("/teste/eco", null, "");
        MockHttpServletResponse resp = executar(req);

        assertThat(resp.getStatus()).isEqualTo(400);
        assertThat(resp.getContentAsString()).contains("\"codigo\":\"DADOS_INVALIDOS\"");
        assertThat(respostaAssinadaCorretamente(resp, req.buildRequest(null).getHeader("X-Signature"))).isTrue();
    }

    @Test
    void deveLiberarAdminEActuatorSemHmacMasAssinarAResposta() throws Exception {
        MockHttpServletResponse admin = executar(get("/admin/teste-eco"));
        MockHttpServletResponse health = executar(get("/actuator/health"));

        assertThat(admin.getStatus()).isEqualTo(200);
        assertThat(health.getStatus()).isEqualTo(200);
        assertThat(respostaAssinadaCorretamente(admin, "")).isTrue();
        assertThat(respostaAssinadaCorretamente(health, "")).isTrue();
    }
}
