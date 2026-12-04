package br.com.portabilidade.domain.shared;

/** Violação de regra de negócio. Java puro (sem Spring): a tradução para HTTP fica nos adapters. */
public class DomainException extends RuntimeException {

    public DomainException(String mensagem) {
        super(mensagem);
    }
}
