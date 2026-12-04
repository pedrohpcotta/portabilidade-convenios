package br.com.centralconvenios.mock.support;

import br.com.centralconvenios.mock.simulation.Pausador;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Registra as pausas sem dormir; o gancho deixa o teste observar o estado no momento da pausa. */
public final class PausadorDeTeste implements Pausador {

    private final List<Duration> pausas = new CopyOnWriteArrayList<>();
    private volatile Runnable gancho = () -> { };

    @Override
    public void pausar(Duration duracao) {
        pausas.add(duracao);
        gancho.run();
    }

    public List<Duration> pausas() {
        return List.copyOf(pausas);
    }

    public void aoPausar(Runnable acao) {
        this.gancho = acao;
    }

    public void limpar() {
        pausas.clear();
        gancho = () -> { };
    }
}
