package br.com.portabilidade.application.port.out.central;

import java.time.Duration;
import java.util.Optional;

/**
 * Falha tipada da integração com a Central (06 §4, RNF-04). A aplicação decide retry ou estado terminal só por
 * {@link #retentavel()}, sem olhar detalhes de HTTP.
 */
public abstract sealed class CentralIntegracaoException extends RuntimeException
        permits CentralIndisponivelException, CentralTimeoutException, CentralRespostaInvalidaException,
        CentralRejeicaoException, CentralErroClienteException {

    private final Integer httpStatus;

    protected CentralIntegracaoException(String mensagem, Integer httpStatus, Throwable causa) {
        super(mensagem, causa);
        this.httpStatus = httpStatus;
    }

    public abstract boolean retentavel();

    /** Status HTTP recebido da Central; {@code null} em falhas de transporte. */
    public Integer httpStatus() {
        return httpStatus;
    }

    public Optional<Duration> retryAfter() {
        return Optional.empty();
    }
}
