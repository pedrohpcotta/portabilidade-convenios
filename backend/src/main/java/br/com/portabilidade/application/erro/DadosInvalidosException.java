package br.com.portabilidade.application.erro;

/** Campo de entrada inválido detectado pela aplicação (ex.: convênio inexistente, D36). Vira {@code VALIDACAO}. */
public final class DadosInvalidosException extends NegocioException {

    private final String campo;
    private final String mensagemCampo;

    public DadosInvalidosException(String campo, String mensagemCampo) {
        super("Dados inválidos: " + campo + " " + mensagemCampo);
        this.campo = campo;
        this.mensagemCampo = mensagemCampo;
    }

    public String campo() {
        return campo;
    }

    public String mensagemCampo() {
        return mensagemCampo;
    }
}
