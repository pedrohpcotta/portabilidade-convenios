package br.com.portabilidade.adapter.in.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** As linhas de log de um envio feito pelo worker trazem o operacaoId do MDC (padrão de log do application.yml). */
@ExtendWith(OutputCaptureExtension.class)
class LogDosWorkersApiTest extends AssincronoTestBase {

    @Test
    void linhasDoEnvioPeloWorkerTrazemOOperacaoIdDoMdc(CapturedOutput saida) {
        UUID id = criarOperacao();
        stub.envioAceita("PROT-LOG");

        envio();

        List<String> doEnvio = Arrays.stream(saida.getAll().split("\n"))
                .filter(l -> l.contains("aceita pela Central")).toList();
        assertThat(doEnvio).singleElement().asString().contains("[op:" + id + "]");
        List<String> daCriacao = Arrays.stream(saida.getAll().split("\n"))
                .filter(l -> l.contains("solicitada:")).toList();
        assertThat(daCriacao).singleElement().asString().as("fora do worker não há operacaoId").contains("[op:]");
    }
}
