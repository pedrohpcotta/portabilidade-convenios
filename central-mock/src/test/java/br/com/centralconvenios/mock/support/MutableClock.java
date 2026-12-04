package br.com.centralconvenios.mock.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/** Relógio controlável nos testes: o tempo só anda quando o teste manda (sem Thread.sleep). */
public final class MutableClock extends Clock {

    private final AtomicReference<Instant> agora;
    private final ZoneId zona;

    public MutableClock(Instant inicio, ZoneId zona) {
        this.agora = new AtomicReference<>(inicio);
        this.zona = zona;
    }

    public void avancar(Duration duracao) {
        agora.updateAndGet(instante -> instante.plus(duracao));
    }

    @Override
    public ZoneId getZone() {
        return zona;
    }

    @Override
    public Clock withZone(ZoneId novaZona) {
        return new MutableClock(agora.get(), novaZona);
    }

    @Override
    public Instant instant() {
        return agora.get();
    }
}
