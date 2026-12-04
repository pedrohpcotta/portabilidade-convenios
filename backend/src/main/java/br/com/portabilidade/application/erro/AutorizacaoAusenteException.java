package br.com.portabilidade.application.erro;

/** CA-02.1: beneficiário sem autorização (opt-in) local. */
public final class AutorizacaoAusenteException extends NegocioException {

    public AutorizacaoAusenteException() {
        super("O beneficiário não tem autorização (opt-in) registrada. Registre a autorização antes de continuar.");
    }
}
