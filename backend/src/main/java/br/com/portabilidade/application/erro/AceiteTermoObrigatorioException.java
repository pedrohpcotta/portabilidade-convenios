package br.com.portabilidade.application.erro;

/** CA-01.1: opt-in sem {@code aceiteTermo = true}. */
public final class AceiteTermoObrigatorioException extends NegocioException {

    public AceiteTermoObrigatorioException() {
        super("É preciso aceitar o termo de consentimento para registrar a autorização.");
    }
}
