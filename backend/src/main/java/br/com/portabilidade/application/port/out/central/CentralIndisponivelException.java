package br.com.portabilidade.application.port.out.central;

import java.time.Duration;
import java.util.Optional;

/** Connection refused, host desconhecido, conexão fechada, 500/502/503 e 429 (com Retry-After). Retentável. */
public final class CentralIndisponivelException extends CentralIntegracaoException {

    private final Duration retryAfter;

    public CentralIndisponivelException(String mensagem, Integer httpStatus, Duration retryAfter, Throwable causa) {
        super(mensagem, httpStatus, causa);
        this.retryAfter = retryAfter;
    }

    @Override
    public boolean retentavel() {
        return true;
    }

    @Override
    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
