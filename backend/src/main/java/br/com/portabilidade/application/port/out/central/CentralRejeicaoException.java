package br.com.portabilidade.application.port.out.central;

/** 422 com código de negócio, ou 403 {@code AUTORIZACAO_NAO_ENCONTRADA}. Não retentável. */
public final class CentralRejeicaoException extends CentralIntegracaoException {

    private final String codigo;
    private final String mensagemCentral;

    public CentralRejeicaoException(int httpStatus, String codigo, String mensagemCentral) {
        super("Central rejeitou (" + httpStatus + " " + codigo + "): " + mensagemCentral, httpStatus, null);
        this.codigo = codigo;
        this.mensagemCentral = mensagemCentral;
    }

    @Override
    public boolean retentavel() {
        return false;
    }

    public String codigo() {
        return codigo;
    }

    public String mensagemCentral() {
        return mensagemCentral;
    }
}
