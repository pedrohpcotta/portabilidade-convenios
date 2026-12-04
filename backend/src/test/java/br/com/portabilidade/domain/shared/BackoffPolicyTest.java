package br.com.portabilidade.domain.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** U-04 — nunca passa do cap, teto cresce exponencialmente, determinístico com seed. */
class BackoffPolicyTest {

    private final BackoffPolicy policy = new BackoffPolicy(Duration.ofSeconds(1), Duration.ofSeconds(30));

    /** Sempre o maior valor possível: expõe o teto do sorteio. */
    private static final RandomGenerator MAXIMO = new RandomGenerator() {
        @Override
        public long nextLong() {
            return Long.MAX_VALUE;
        }

        @Override
        public long nextLong(long bound) {
            return bound - 1;
        }
    };

    @Test
    void tetoCresceExponencialmenteAteOCap() {
        List<Long> tetos = IntStream.rangeClosed(0, 7).mapToObj(t -> policy.delay(t, MAXIMO).toMillis()).toList();

        assertThat(tetos).containsExactly(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L, 30_000L);
    }

    @Test
    void nuncaPassaDoCapNemComTentativasEnormes() {
        Random rnd = new Random(7);
        for (int tentativa = 0; tentativa < 200; tentativa++) {
            Duration d = policy.delay(tentativa, rnd);
            assertThat(d).isBetween(Duration.ZERO, Duration.ofSeconds(30));
        }
        assertThat(policy.delay(Integer.MAX_VALUE, MAXIMO)).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void deveSerDeterministicoComAMesmaSeed() {
        Random a = new Random(42);
        Random b = new Random(42);

        List<Duration> sa = IntStream.range(0, 10).mapToObj(t -> policy.delay(t, a)).toList();
        List<Duration> sb = IntStream.range(0, 10).mapToObj(t -> policy.delay(t, b)).toList();

        assertThat(sa).isEqualTo(sb);
    }

    @Test
    void retryAfterMaiorQueODelayPrevalece() {
        assertThat(policy.delayRespeitando(Duration.ofSeconds(5), 0, MAXIMO)).isEqualTo(Duration.ofSeconds(5));
        assertThat(policy.delayRespeitando(Duration.ofSeconds(1), 3, MAXIMO)).isEqualTo(Duration.ofSeconds(8));
    }
}
