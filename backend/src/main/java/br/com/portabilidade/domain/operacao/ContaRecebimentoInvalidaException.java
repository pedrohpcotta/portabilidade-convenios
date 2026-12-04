package br.com.portabilidade.domain.operacao;

import br.com.portabilidade.domain.shared.DomainException;

/** Campo da conta fora do formato (CA-03.5). A mensagem nunca leva o valor recebido. */
public class ContaRecebimentoInvalidaException extends DomainException {

    private final String campo;
    private final String regra;

    public ContaRecebimentoInvalidaException(String campo, String regra) {
        super("Conta de recebimento inválida: " + campo + " " + regra);
        this.campo = campo;
        this.regra = regra;
    }

    public String campo() {
        return campo;
    }

    public String regra() {
        return regra;
    }
}
