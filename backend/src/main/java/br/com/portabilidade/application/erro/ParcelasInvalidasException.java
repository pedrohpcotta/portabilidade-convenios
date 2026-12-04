package br.com.portabilidade.application.erro;

/** CA-03.3: lista de parcelas vazia ou com repetição. */
public final class ParcelasInvalidasException extends NegocioException {

    public enum Problema { VAZIAS, DUPLICADA }

    private final Problema problema;

    public ParcelasInvalidasException(Problema problema) {
        super(problema == Problema.VAZIAS
                ? "Selecione ao menos uma parcela."
                : "A lista de parcelas tem parcela repetida.");
        this.problema = problema;
    }

    public Problema problema() {
        return problema;
    }
}
