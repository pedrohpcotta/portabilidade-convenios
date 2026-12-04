package br.com.portabilidade.domain.operacao;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** Hash canônico de idempotência (03 §Hash canônico): a ordem das parcelas não altera o resultado. */
public final class RequestHash {

    private RequestHash() {
    }

    public static String calcular(String beneficiarioId, List<String> parcelaIds, ContaRecebimento conta) {
        String canonica = beneficiarioId + "|"
                + String.join(",", parcelaIds.stream().sorted().toList()) + "|"
                + conta.banco() + "|"
                + conta.agencia() + "|"
                + conta.conta();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonica.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível na JVM", e);
        }
    }
}
