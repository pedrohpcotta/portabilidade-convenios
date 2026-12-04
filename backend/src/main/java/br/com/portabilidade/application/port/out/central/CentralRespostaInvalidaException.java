package br.com.portabilidade.application.port.out.central;

/**
 * Assinatura de resposta inválida, JSON malformado, campo obrigatório ausente ou status não previsto.
 * Retentável, limitado às tentativas configuradas.
 */
public final class CentralRespostaInvalidaException extends CentralIntegracaoException {

    public CentralRespostaInvalidaException(String mensagem, Integer httpStatus, Throwable causa) {
        super(mensagem, httpStatus, causa);
    }

    @Override
    public boolean retentavel() {
        return true;
    }
}
