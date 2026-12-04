package br.com.centralconvenios.mock.simulation;

/** Falha sorteada para uma requisição (04 §Falhas aleatórias, D9). */
public enum Falha {
    NENHUMA,
    /** 503 CENTRAL_INDISPONIVEL, sem processar. */
    INDISPONIVEL,
    /** Dorme {@code duracaoTimeout} e responde 504 CENTRAL_TIMEOUT, sem processar. */
    TIMEOUT,
    /** Só no POST de operação: processa, grava e então dorme (resposta perdida). */
    TIMEOUT_APOS_PROCESSAR,
    /** Sem processar: corpo JSON truncado ou assinatura de resposta errada (50/50). */
    RESPOSTA_INVALIDA
}
