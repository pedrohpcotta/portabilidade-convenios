package br.com.portabilidade.support;

import java.util.random.RandomGenerator;

/** Jitter determinístico: sempre o teto do intervalo, então {@code delay(t) = min(max, base × 2^t)}. */
public final class RandomNoTeto implements RandomGenerator {

    @Override
    public long nextLong() {
        return Long.MAX_VALUE;
    }

    @Override
    public long nextLong(long bound) {
        return bound - 1;
    }
}
