package br.com.centralconvenios.mock.api;

/** Falha simulada: a resposta sai com corpo JSON truncado (D9). Tratada pelo {@link ApiExceptionHandler}. */
public class RespostaMalformadaException extends RuntimeException {

    public RespostaMalformadaException() {
        super("Resposta malformada simulada", null, false, false);
    }
}
