package br.com.centralconvenios.mock.api;

import org.springframework.http.HttpStatus;

/** Erro de negócio da Central, traduzido para {@link ErroResponse} pelo {@link ApiExceptionHandler}. */
public class CentralException extends RuntimeException {

    private final HttpStatus status;
    private final String codigo;

    public CentralException(HttpStatus status, String codigo, String mensagem) {
        super(mensagem);
        this.status = status;
        this.codigo = codigo;
    }

    public HttpStatus status() {
        return status;
    }

    public String codigo() {
        return codigo;
    }
}
