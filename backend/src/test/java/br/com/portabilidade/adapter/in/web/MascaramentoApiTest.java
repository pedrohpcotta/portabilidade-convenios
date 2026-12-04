package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * RNF-08: dados bancários nunca aparecem completos nos logs nem nas respostas (conta mascarada {@code *****-0}).
 * Captura toda a saída do backend durante um fluxo completo, incluindo os erros de validação da conta.
 */
@ExtendWith(OutputCaptureExtension.class)
class MascaramentoApiTest extends OperacaoApiTestBase {

    private static final String CONTA_COMPLETA = "56789-0";
    private static final String CONTA_INVALIDA_COMPLETA = "123456789012-3";

    @Test
    void contaCompletaNaoApareceNosLogsNemNasRespostas(CapturedOutput saida) {
        agendaPadrao();
        stub.conveniosRetorna(CONVENIOS);
        String chave = novaChave();
        List<Resposta> respostas = new ArrayList<>();

        Resposta criada = criar(chave, "PAR-1");
        respostas.add(criada);
        respostas.add(criar(chave, "PAR-1"));
        respostas.add(get("/api/v1/operacoes/" + criada.corpo().get("id").asText()));
        respostas.add(get("/api/v1/operacoes/" + criada.corpo().get("id").asText() + "/eventos"));
        respostas.add(get("/api/v1/operacoes?beneficiarioId=" + BENEFICIARIO));
        respostas.add(get("/api/v1/carteira?beneficiarioId=" + BENEFICIARIO));
        respostas.add(criar(novaChave(), corpo(Map.of("banco", "34", "agencia", "1234", "conta", CONTA_COMPLETA),
                "PAR-2")));
        respostas.add(criar(novaChave(), corpo(Map.of("banco", "341", "agencia", "1234",
                "conta", CONTA_INVALIDA_COMPLETA + "X"), "PAR-2")));

        assertThat(criada.status()).isEqualTo(202);
        assertThat(respostas.get(6).status()).isEqualTo(400);
        assertThat(respostas.get(7).status()).isEqualTo(400);
        assertThat(saida.getAll()).as("o log da criação saiu, mascarado").contains("conta=*****-0");
        assertThat(saida.getAll()).doesNotContain(CONTA_COMPLETA).doesNotContain(CONTA_INVALIDA_COMPLETA);
        assertThat(respostas).allSatisfy(r -> assertThat(r.bruto())
                .doesNotContain(CONTA_COMPLETA).doesNotContain(CONTA_INVALIDA_COMPLETA));
    }
}
