package br.com.portabilidade.domain.operacao;

import java.util.Objects;

/** Evento já gravado na trilha, com o id sequencial da tabela (ordem de gravação). */
public record EventoRegistrado(long id, EventoOperacao evento) {

    public EventoRegistrado {
        Objects.requireNonNull(evento, "evento");
    }
}
