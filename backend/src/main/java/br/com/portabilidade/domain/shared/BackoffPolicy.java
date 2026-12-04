package br.com.portabilidade.domain.shared;

import java.time.Duration;
import java.util.Objects;
import java.util.random.RandomGenerator;

/** Backoff exponencial com teto e full jitter (06 §3). RandomGenerator injetável para testes determinísticos. */
public record BackoffPolicy(Duration base, Duration max) {

    /** Limita o expoente: 2^20 × base já passa de qualquer cap razoável e evita overflow. */
    private static final int EXPOENTE_MAXIMO = 20;

    public BackoffPolicy {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(max, "max");
        if (base.isZero() || base.isNegative() || max.compareTo(base) < 0) {
            throw new IllegalArgumentException("exige 0 < base <= max");
        }
    }

    public Duration delay(int tentativa, RandomGenerator rnd) {
        if (tentativa < 0) {
            throw new IllegalArgumentException("tentativa deve ser >= 0");
        }
        long teto = Math.min(max.toMillis(), base.toMillis() * (1L << Math.min(tentativa, EXPOENTE_MAXIMO)));
        return Duration.ofMillis(rnd.nextLong(teto + 1)); // full jitter
    }

    /** Com Retry-After da Central: o maior entre ele e o delay sorteado (06 §3). */
    public Duration delayRespeitando(Duration retryAfter, int tentativa, RandomGenerator rnd) {
        Duration delay = delay(tentativa, rnd);
        return retryAfter != null && retryAfter.compareTo(delay) > 0 ? retryAfter : delay;
    }
}
