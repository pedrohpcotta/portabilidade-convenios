package br.com.portabilidade.application.port.in;

import br.com.portabilidade.domain.autorizacao.Autorizacao;
import java.util.List;

/** RF-01: opt-in do beneficiário num convênio, idempotente pela chave natural (beneficiário, convênio). */
public interface RegistrarAutorizacao {

    /** {@code aceiteTermo} pode vir nulo do cliente: só {@code TRUE} é aceite (CA-01.1). */
    ResultadoAutorizacao registrar(String beneficiarioId, String convenioId, Boolean aceiteTermo);

    List<Autorizacao> listar(String beneficiarioId);

    /** {@code criada = false} quando o opt-in já existia (CA-01.3, 200). */
    record ResultadoAutorizacao(Autorizacao autorizacao, boolean criada) {
    }
}
