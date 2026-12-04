package br.com.centralconvenios.mock.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.centralconvenios.mock.security.HmacSigner;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/** Monta cenários de operação pela API, como o backend faria. */
public final class OperacaoTeste {

    public static final String CREDOR = "NOVA-CREDORA-SA";
    public static final String BANCO = "341";
    public static final String AGENCIA = "1234";
    public static final String CONTA = "56789-0";

    private final MockMvc mvc;

    public OperacaoTeste(MockMvc mvc) {
        this.mvc = mvc;
    }

    public static String beneficiarioUnico(String prefixo) {
        return prefixo + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    public void autorizar(String beneficiarioId, String convenioId) throws Exception {
        mvc.perform(AssinaturaTeste.post("/autorizacoes",
                        "{\"beneficiarioId\":\"" + beneficiarioId + "\",\"convenioId\":\"" + convenioId + "\"}"))
                .andExpect(status().isCreated());
    }

    public String agenda(String beneficiarioId) throws Exception {
        return mvc.perform(AssinaturaTeste.get("/beneficiarios/" + beneficiarioId + "/agenda"))
                .andReturn().getResponse().getContentAsString();
    }

    public List<String> parcelasComStatus(String beneficiarioId, String statusParcela) throws Exception {
        return JsonPath.read(agenda(beneficiarioId), "$[?(@.status == '" + statusParcela + "')].parcelaId");
    }

    public String statusDaParcela(String beneficiarioId, String parcelaId) throws Exception {
        List<String> status = JsonPath.read(agenda(beneficiarioId), "$[?(@.parcelaId == '" + parcelaId + "')].status");
        return status.getFirst();
    }

    public String credorDaParcela(String beneficiarioId, String parcelaId) throws Exception {
        List<String> credor = JsonPath.read(agenda(beneficiarioId),
                "$[?(@.parcelaId == '" + parcelaId + "')].credorAtual");
        return credor.getFirst();
    }

    /** Autoriza CONV-001 e devolve {@code quantidade} parcelas ABERTA. */
    public List<String> prepararParcelasAbertas(String beneficiarioId, int quantidade) throws Exception {
        autorizar(beneficiarioId, "CONV-001");
        autorizar(beneficiarioId, "CONV-002");
        return parcelasComStatus(beneficiarioId, "ABERTA").subList(0, quantidade);
    }

    public static String assinatura(String beneficiarioId, List<String> parcelas, String conta) {
        return AssinaturaTeste.signer().assinarOperacao(
                HmacSigner.stringCanonicaOperacao(beneficiarioId, parcelas, CREDOR, BANCO, AGENCIA, conta));
    }

    public static String corpo(String beneficiarioId, List<String> parcelas, String conta, String assinatura) {
        String lista = parcelas.stream().map(p -> "\"" + p + "\"").collect(Collectors.joining(","));
        return "{\"beneficiarioId\":\"" + beneficiarioId + "\","
                + "\"parcelas\":[" + lista + "],"
                + "\"credorCessionario\":\"" + CREDOR + "\","
                + "\"contaRecebimento\":{\"banco\":\"" + BANCO + "\",\"agencia\":\"" + AGENCIA
                + "\",\"conta\":\"" + conta + "\"},"
                + "\"assinatura\":\"" + assinatura + "\"}";
    }

    public static String corpoValido(String beneficiarioId, List<String> parcelas) {
        return corpo(beneficiarioId, parcelas, CONTA, assinatura(beneficiarioId, parcelas, CONTA));
    }

    public MockHttpServletResponse enviar(String idempotencyKey, String corpo) throws Exception {
        return mvc.perform(AssinaturaTeste.post("/operacoes-portabilidade", idempotencyKey, corpo))
                .andReturn().getResponse();
    }

    public MockHttpServletResponse consultar(String protocolo) throws Exception {
        return mvc.perform(AssinaturaTeste.get("/operacoes-portabilidade/" + protocolo)).andReturn().getResponse();
    }

    public static String protocolo(MockHttpServletResponse resposta) throws Exception {
        return JsonPath.read(resposta.getContentAsString(), "$.protocolo");
    }

    public static String codigo(MockHttpServletResponse resposta) throws Exception {
        return JsonPath.read(resposta.getContentAsString(), "$.codigo");
    }
}
