package br.com.portabilidade.application.erro;

/** RNF-02: mesma {@code Idempotency-Key} com payload diferente. */
public final class IdempotencyKeyReutilizadaException extends NegocioException {

    public IdempotencyKeyReutilizadaException(String idempotencyKey) {
        super("A Idempotency-Key " + idempotencyKey + " já foi usada com outro conteúdo. Gere uma nova chave.");
    }
}
