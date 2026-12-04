package br.com.centralconvenios.mock.simulation;

import java.time.Instant;

/** Resultado decidido no aceite (04 §Processamento assíncrono): aplicado pelo job em {@code confirmarEm}. */
public record DecisaoOperacao(ResultadoOperacao resultado, String motivoRejeicao, Instant confirmarEm) {

    public enum ResultadoOperacao {
        CONFIRMADA, REJEITADA
    }
}
