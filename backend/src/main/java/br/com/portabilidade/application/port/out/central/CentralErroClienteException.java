package br.com.portabilidade.application.port.out.central;

/** 400/401/404 (e 403 com outro código) inesperados: bug ou configuração nossa. Não retentável. */
public final class CentralErroClienteException extends CentralIntegracaoException {

    private final String codigo;

    public CentralErroClienteException(int httpStatus, String codigo) {
        super("Erro de cliente na chamada à Central (" + httpStatus + " " + codigo + ")", httpStatus, null);
        this.codigo = codigo;
    }

    @Override
    public boolean retentavel() {
        return false;
    }

    /** Código do corpo de erro da Central; {@code null} se o corpo não for legível. */
    public String codigo() {
        return codigo;
    }
}
