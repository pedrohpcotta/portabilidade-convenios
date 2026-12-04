package br.com.portabilidade.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Relógio que delega para outro, trocável em runtime. O stub da Central assina e verifica com ele, para acompanhar o
 * {@link MutableClock} do backend nos testes que avançam o tempo (D51).
 */
public final class RelogioAjustavel extends Clock {

    private final AtomicReference<Clock> alvo = new AtomicReference<>(Clock.systemUTC());

    public void usar(Clock clock) {
        alvo.set(Objects.requireNonNull(clock, "clock"));
    }

    @Override
    public Instant instant() {
        return alvo.get().instant();
    }

    @Override
    public ZoneId getZone() {
        return alvo.get().getZone();
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return alvo.get().withZone(zone);
    }
}
