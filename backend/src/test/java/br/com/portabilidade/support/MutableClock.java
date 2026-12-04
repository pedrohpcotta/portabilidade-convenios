package br.com.portabilidade.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/** Relógio controlável dos testes (08 §Perfil test): avança só quando o teste manda. Thread-safe. */
public final class MutableClock extends Clock {

    private final AtomicReference<Instant> agora;
    private final ZoneId zona;

    public MutableClock(Instant inicio, ZoneId zona) {
        this.agora = new AtomicReference<>(inicio);
        this.zona = zona;
    }

    public void avancar(Duration duracao) {
        agora.updateAndGet(i -> i.plus(duracao));
    }

    public void definir(Instant instante) {
        agora.set(instante);
    }

    @Override
    public Instant instant() {
        return agora.get();
    }

    @Override
    public ZoneId getZone() {
        return zona;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(agora.get(), zone);
    }
}
