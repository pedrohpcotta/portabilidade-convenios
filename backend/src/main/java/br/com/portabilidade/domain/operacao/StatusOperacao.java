package br.com.portabilidade.domain.operacao;

import java.util.Set;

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

    /** Agrupamento exibido ao usuário (CA-04.2). */
    public StatusExibicao exibicao() {
        return switch (this) {
            case SOLICITADA, PENDENTE -> StatusExibicao.PENDENTE;
            case CONFIRMADA, CONCLUIDA -> StatusExibicao.CONFIRMADA;
            case REJEITADA -> StatusExibicao.REJEITADA;
            case FALHA_ENVIO, EXPIRADA -> StatusExibicao.FALHA;
        };
    }

    /** Ações que a UI pode oferecer neste status. */
    public Set<AcaoOperacao> acoesDisponiveis() {
        return switch (this) {
            case FALHA_ENVIO -> Set.of(AcaoOperacao.REENVIAR);
            case EXPIRADA -> Set.of(AcaoOperacao.RECONSULTAR);
            default -> Set.of();
        };
    }

    /** Parcelas ficam reservadas (ativa) em todos os status, exceto REJEITADA. */
    public boolean reservaParcelas() {
        return this != REJEITADA;
    }
}
