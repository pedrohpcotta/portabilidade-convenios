package br.com.portabilidade.domain.operacao;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Erro de uma chamada à Central, como entra no detalhe dos eventos (tipo, httpStatus, mensagem). */
public record ErroIntegracao(String tipo, Integer httpStatus, String mensagem) {

    public ErroIntegracao {
        Objects.requireNonNull(tipo, "tipo");
    }

    Map<String, Object> comoDetalhe() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tipo", tipo);
        m.put("httpStatus", httpStatus);
        m.put("mensagem", mensagem);
        return m;
    }
}
