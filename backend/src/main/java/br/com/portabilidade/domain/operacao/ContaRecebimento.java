package br.com.portabilidade.domain.operacao;

import java.util.regex.Pattern;

/** Conta de recebimento (CA-03.5). Nunca expõe a conta completa em toString/logs (RNF, mascaramento). */
public record ContaRecebimento(String banco, String agencia, String conta) {

    private static final Pattern BANCO = Pattern.compile("\\d{3}");
    private static final Pattern AGENCIA = Pattern.compile("\\d{4}");
    private static final Pattern CONTA = Pattern.compile("\\d{1,12}-\\d");

    public ContaRecebimento {
        exigir("banco", banco, BANCO, "deve ter 3 dígitos");
        exigir("agencia", agencia, AGENCIA, "deve ter 4 dígitos");
        exigir("conta", conta, CONTA, "deve ter de 1 a 12 dígitos, '-' e o dígito verificador");
    }

    private static void exigir(String campo, String valor, Pattern formato, String regra) {
        if (valor == null || !formato.matcher(valor).matches()) {
            throw new ContaRecebimentoInvalidaException(campo, regra);
        }
    }

    /** {@code *****-<dígito verificador>}. */
    public String mascarada() {
        return "*****-" + conta.charAt(conta.length() - 1);
    }

    @Override
    public String toString() {
        return "ContaRecebimento[banco=" + banco + ", agencia=" + agencia + ", conta=" + mascarada() + "]";
    }
}
