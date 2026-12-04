package br.com.centralconvenios.mock.support;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.random.RandomGenerator;

/**
 * {@link RandomGenerator} determinístico para os testes. {@code nextDouble()} consome a fila programada e,
 * vazia, devolve 0.99 (sem falha, sem rejeição); {@code nextLong(bound)} devolve 0 (latência mínima).
 */
public final class RandomFixo implements RandomGenerator {

    private final Deque<Double> doubles = new ArrayDeque<>();
    private volatile boolean proximoBoolean = true;

    public synchronized void proximosDoubles(double... valores) {
        doubles.clear();
        for (double v : valores) {
            doubles.addLast(v);
        }
    }

    public void proximoBoolean(boolean valor) {
        this.proximoBoolean = valor;
    }

    public synchronized void limpar() {
        doubles.clear();
        proximoBoolean = true;
    }

    @Override
    public synchronized double nextDouble() {
        Double proximo = doubles.pollFirst();
        return proximo == null ? 0.99 : proximo;
    }

    @Override
    public boolean nextBoolean() {
        return proximoBoolean;
    }

    @Override
    public long nextLong(long bound) {
        return 0;
    }

    @Override
    public int nextInt(int bound) {
        return 0;
    }

    @Override
    public long nextLong() {
        return 0;
    }
}
