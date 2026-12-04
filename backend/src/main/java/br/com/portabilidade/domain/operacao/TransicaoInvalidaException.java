package br.com.portabilidade.domain.operacao;

import br.com.portabilidade.domain.shared.DomainException;

/** Ação não permitida no status atual (transição fora da tabela ou método chamado no status errado, D19). */
public class TransicaoInvalidaException extends DomainException {

    private final StatusOperacao statusAtual;
    private final String acao;

    public TransicaoInvalidaException(StatusOperacao statusAtual, String acao) {
        super("Ação '" + acao + "' não permitida no status " + statusAtual);
        this.statusAtual = statusAtual;
        this.acao = acao;
    }

    public StatusOperacao statusAtual() {
        return statusAtual;
    }

    public String acao() {
        return acao;
    }
}
