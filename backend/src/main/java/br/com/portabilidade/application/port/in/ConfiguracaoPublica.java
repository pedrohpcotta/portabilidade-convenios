package br.com.portabilidade.application.port.in;

/** Valores de configuração que o frontend exibe (05 §Configuração, D68): uma só fonte, o backend. */
public record ConfiguracaoPublica(String credorCessionario, String termoVersao) {
}
