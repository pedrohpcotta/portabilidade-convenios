package br.com.portabilidade.domain.operacao;

/** Status da operação e transições permitidas — fonte única da tabela de 03-domain-model.md. */
public enum StatusOperacao {
    SOLICITADA, PENDENTE, CONFIRMADA, CONCLUIDA, REJEITADA, FALHA_ENVIO, EXPIRADA;

    public boolean podeTransicionarPara(StatusOperacao novo) {
        return switch (this) {
            case SOLICITADA -> novo == PENDENTE || novo == REJEITADA || novo == FALHA_ENVIO;
            case PENDENTE -> novo == CONFIRMADA || novo == REJEITADA || novo == EXPIRADA;
            case CONFIRMADA -> novo == CONCLUIDA;
            case FALHA_ENVIO -> novo == SOLICITADA;
            case EXPIRADA -> novo == PENDENTE;
            case CONCLUIDA, REJEITADA -> false;
        };
    }

    /** Sem saída: CONCLUIDA e REJEITADA. */
    public boolean terminal() {
        return this == CONCLUIDA || this == REJEITADA;
    }

    /** A UI para o polling: terminais + FALHA_ENVIO e EXPIRADA (aguardam ação do usuário). */
    public boolean terminalParaPolling() {
        return terminal() || this == FALHA_ENVIO || this == EXPIRADA;
    }

    /** Parcelas ficam reservadas (ativa) em todos os status, exceto REJEITADA. */
    public boolean reservaParcelas() {
        return this != REJEITADA;
    }
}
