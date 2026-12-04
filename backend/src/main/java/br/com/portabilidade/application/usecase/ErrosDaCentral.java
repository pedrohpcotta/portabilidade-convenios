package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.port.out.central.CentralErroClienteException;
import br.com.portabilidade.application.port.out.central.CentralIndisponivelException;
import br.com.portabilidade.application.port.out.central.CentralIntegracaoException;
import br.com.portabilidade.application.port.out.central.CentralRejeicaoException;
import br.com.portabilidade.application.port.out.central.CentralRespostaInvalidaException;
import br.com.portabilidade.application.port.out.central.CentralTimeoutException;
import br.com.portabilidade.domain.operacao.ErroIntegracao;

/** Falha da Central → {@link ErroIntegracao} da trilha, com o código do catálogo como tipo (D47). */
final class ErrosDaCentral {

    private ErrosDaCentral() {
    }

    static ErroIntegracao paraTrilha(CentralIntegracaoException e) {
        String tipo = switch (e) {
            case CentralIndisponivelException x -> "CENTRAL_INDISPONIVEL";
            case CentralTimeoutException x -> "CENTRAL_TIMEOUT";
            case CentralRespostaInvalidaException x -> "CENTRAL_RESPOSTA_INVALIDA";
            case CentralErroClienteException x -> "CENTRAL_ERRO_CLIENTE";
            case CentralRejeicaoException x -> "CENTRAL_REJEICAO:" + x.codigo();
        };
        return new ErroIntegracao(tipo, e.httpStatus(), e.getMessage());
    }
}
