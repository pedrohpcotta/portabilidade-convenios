package br.com.portabilidade.domain.operacao;

import br.com.portabilidade.domain.shared.DomainException;

public class ContaRecebimentoInvalidaException extends DomainException {

    public ContaRecebimentoInvalidaException(String campo, String regra) {
        super("Conta de recebimento inválida: " + campo + " " + regra);
    }
}
