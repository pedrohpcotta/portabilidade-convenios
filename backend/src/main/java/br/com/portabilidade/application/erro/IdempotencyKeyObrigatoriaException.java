package br.com.portabilidade.application.erro;

/** CA-03.1 e D34: header {@code Idempotency-Key} ausente ou que não é UUID. */
public final class IdempotencyKeyObrigatoriaException extends NegocioException {

    public IdempotencyKeyObrigatoriaException(String motivo) {
        super("O header Idempotency-Key é obrigatório e deve ser um UUID (" + motivo + ").");
    }
}
