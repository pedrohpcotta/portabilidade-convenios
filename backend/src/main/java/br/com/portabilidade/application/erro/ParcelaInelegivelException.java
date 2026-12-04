package br.com.portabilidade.application.erro;

/**
 * CA-03.3: parcela inelegível ou ausente da agenda. {@code motivo} é um {@code MotivoInelegibilidade} ou
 * {@link #NAO_ENCONTRADA_NA_AGENDA}.
 */
public final class ParcelaInelegivelException extends NegocioException {

    public static final String NAO_ENCONTRADA_NA_AGENDA = "NAO_ENCONTRADA_NA_AGENDA";

    private final String parcelaId;
    private final String motivo;

    public ParcelaInelegivelException(String parcelaId, String motivo) {
        super("A parcela " + parcelaId + " não é elegível para portabilidade (" + motivo + ").");
        this.parcelaId = parcelaId;
        this.motivo = motivo;
    }

    public String parcelaId() {
        return parcelaId;
    }

    public String motivo() {
        return motivo;
    }
}
