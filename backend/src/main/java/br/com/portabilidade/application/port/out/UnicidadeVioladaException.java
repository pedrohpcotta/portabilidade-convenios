package br.com.portabilidade.application.port.out;

/**
 * Violação de unicidade no banco, já identificada pelo nome da constraint no adapter de persistência (D30). A
 * transação em que ocorreu está perdida (rollback); quem trata relê numa transação nova.
 */
public final class UnicidadeVioladaException extends RuntimeException {

    public enum Restricao {
        /** {@code uk_operacao_idempotency_key}: corrida de requisições com a mesma Idempotency-Key (I-03). */
        IDEMPOTENCY_KEY,
        /** {@code uk_parcela_ativa}: parcela já reservada por outra operação ativa (CA-03.4). */
        PARCELA_ATIVA,
        /** {@code uk_autorizacao}: opt-in concorrente do mesmo (beneficiário, convênio). */
        AUTORIZACAO
    }

    private final Restricao restricao;

    public UnicidadeVioladaException(Restricao restricao, Throwable causa) {
        super("Violação de unicidade: " + restricao, causa);
        this.restricao = restricao;
    }

    public Restricao restricao() {
        return restricao;
    }
}
