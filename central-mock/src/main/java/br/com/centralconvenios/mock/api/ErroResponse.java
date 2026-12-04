package br.com.centralconvenios.mock.api;

/** Formato de erro da Central (04 §Formato de erro). */
public record ErroResponse(String codigo, String mensagem) {
}
