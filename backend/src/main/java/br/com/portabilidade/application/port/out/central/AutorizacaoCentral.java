package br.com.portabilidade.application.port.out.central;

import java.time.Instant;

public record AutorizacaoCentral(String autorizacaoId, String beneficiarioId, String convenioId, Instant criadaEm) {
}
