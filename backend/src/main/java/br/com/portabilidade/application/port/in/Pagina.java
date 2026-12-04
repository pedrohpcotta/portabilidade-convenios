package br.com.portabilidade.application.port.in;

import java.util.List;
import java.util.function.Function;

/** Página de resultados (sem tipos do Spring Data na aplicação). {@code pagina} começa em 0. */
public record Pagina<T>(List<T> conteudo, int pagina, int tamanho, long totalElementos, int totalPaginas) {

    public Pagina {
        conteudo = List.copyOf(conteudo);
    }

    public <R> Pagina<R> map(Function<T, R> f) {
        return new Pagina<>(conteudo.stream().map(f).toList(), pagina, tamanho, totalElementos, totalPaginas);
    }
}
