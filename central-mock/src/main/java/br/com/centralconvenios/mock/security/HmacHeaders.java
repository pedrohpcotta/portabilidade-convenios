package br.com.centralconvenios.mock.security;

/** Nomes de headers e atributos do contrato HMAC (04 §Assinatura). */
public final class HmacHeaders {

    public static final String KEY_ID = "X-Key-Id";
    public static final String TIMESTAMP = "X-Timestamp";
    public static final String SIGNATURE = "X-Signature";
    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    /** Atributo de requisição: a simulação pede que a assinatura da resposta seja corrompida (D9). */
    public static final String ATRIBUTO_CORROMPER_ASSINATURA = HmacHeaders.class.getName() + ".corromper";
    /** Simulação (I3): a resposta sai com o corpo truncado, assinada corretamente sobre os bytes truncados. */
    public static final String ATRIBUTO_TRUNCAR_CORPO = HmacHeaders.class.getName() + ".truncar";

    private HmacHeaders() {
    }
}
