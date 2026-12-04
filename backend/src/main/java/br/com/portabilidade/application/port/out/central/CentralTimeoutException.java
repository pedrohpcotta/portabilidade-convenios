package br.com.portabilidade.application.port.out.central;

/** Connect/read timeout ou 504 (D26, D28). Retentável: a Central pode ter processado (idempotência resolve). */
public final class CentralTimeoutException extends CentralIntegracaoException {

    public CentralTimeoutException(String mensagem, Integer httpStatus, Throwable causa) {
        super(mensagem, httpStatus, causa);
    }

    @Override
    public boolean retentavel() {
        return true;
    }
}
