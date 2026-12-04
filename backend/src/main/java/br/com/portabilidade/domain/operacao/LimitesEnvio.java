package br.com.portabilidade.domain.operacao;

/** Limite de tentativas de envio (app.envio.max-tentativas), passado pela application ao agregado (D16). */
public record LimitesEnvio(int maxTentativas) {

    public LimitesEnvio {
        if (maxTentativas <= 0) {
            throw new IllegalArgumentException("maxTentativas deve ser > 0");
        }
    }
}
