package br.com.centralconvenios.mock.simulation;

import java.util.Arrays;

/** Cenários por prefixo do beneficiarioId (04 §Cenários determinísticos, D12). Têm precedência sobre as taxas. */
public enum CenarioDeterministico {
    /** Operação sempre REJEITADA (MARGEM_CONSIGNAVEL_INSUFICIENTE). */
    REJ,
    /** POST de operação sempre 503. */
    INDISP,
    /** Primeiro aceite por Idempotency-Key faz timeout depois de processar. */
    TIMEOUT,
    /** Confirmação em 60 s. */
    LENTO,
    /** POST de operação devolve 422 PARCELA_INDISPONIVEL. */
    RECUSA,
    /** GET de status devolve 2× assinatura inválida, depois a correta. */
    INVALIDA,
    NENHUM;

    public static CenarioDeterministico de(String beneficiarioId) {
        if (beneficiarioId == null || beneficiarioId.isEmpty()) {
            return NENHUM;
        }
        return Arrays.stream(values())
                .filter(c -> c != NENHUM && beneficiarioId.startsWith(c.name()))
                .findFirst()
                .orElse(NENHUM);
    }

    public boolean ativo() {
        return this != NENHUM;
    }
}
