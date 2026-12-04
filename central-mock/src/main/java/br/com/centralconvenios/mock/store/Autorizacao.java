package br.com.centralconvenios.mock.store;

import java.time.Instant;

public record Autorizacao(String autorizacaoId, String beneficiarioId, String convenioId, Instant criadaEm) {
}
