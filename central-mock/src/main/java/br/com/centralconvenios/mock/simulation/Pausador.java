package br.com.centralconvenios.mock.simulation;

import java.time.Duration;

/** Pausa das falhas de timeout (D13). Injetável para os testes não dormirem. */
public interface Pausador {

    void pausar(Duration duracao);
}
