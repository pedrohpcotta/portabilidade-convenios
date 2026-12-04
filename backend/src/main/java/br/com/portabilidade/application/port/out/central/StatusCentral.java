package br.com.portabilidade.application.port.out.central;

import java.time.Duration;
import java.util.Objects;

/** Resultado de {@code GET /operacoes-portabilidade/{protocolo}} (04 §4). */
public sealed interface StatusCentral {

    /** 204: ainda pendente; {@code retryAfter} é o Retry-After válido ou o base-delay da consulta (D25). */
    record Pendente(Duration retryAfter) implements StatusCentral {
        public Pendente {
            Objects.requireNonNull(retryAfter, "retryAfter");
        }
    }

    record Confirmada() implements StatusCentral {
    }

    record Rejeitada(String motivo) implements StatusCentral {
    }
}
