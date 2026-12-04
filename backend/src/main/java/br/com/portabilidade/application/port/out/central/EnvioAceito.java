package br.com.portabilidade.application.port.out.central;

/** 202 da Central; {@code replay} = header {@code Idempotent-Replayed: true}. */
public record EnvioAceito(String protocolo, boolean replay) {
}
