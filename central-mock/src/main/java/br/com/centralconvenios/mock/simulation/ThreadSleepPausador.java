package br.com.centralconvenios.mock.simulation;

import java.time.Duration;
import org.springframework.stereotype.Component;

/** Pausa real: segura a resposta além do read-timeout do backend (3 s). */
@Component
public class ThreadSleepPausador implements Pausador {

    @Override
    public void pausar(Duration duracao) {
        try {
            Thread.sleep(duracao);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
