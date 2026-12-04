package br.com.portabilidade.adapter.out.central;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HMAC-SHA256 do contrato da Central (04 §Assinatura, ADR-0007). Implementação própria do backend: as duas
 * organizações compartilham só o contrato (ADR-0003), e a interoperabilidade é provada pelos golden vectors (D22).
 */
public final class HmacSigner {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final char SEPARADOR = '\n';

    private final SecretKeySpec chave;
    private final Clock clock;
    private final Duration tolerancia;

    public HmacSigner(String secret, Clock clock, Duration tolerancia) {
        if (secret == null || secret.isEmpty()) {
            throw new IllegalArgumentException("secret HMAC da Central é obrigatório");
        }
        this.chave = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.tolerancia = Objects.requireNonNull(tolerancia, "tolerancia");
    }

    public static String sha256Hex(byte[] corpo) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(corpo != null ? corpo : new byte[0]);
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM sem SHA-256", e);
        }
    }

    public String assinarRequisicao(String metodo, String pathComQuery, String timestamp, String idempotencyKey,
                                    byte[] corpo) {
        return hmac(linhas(metodo, pathComQuery, timestamp, nuloComoVazio(idempotencyKey), sha256Hex(corpo)));
    }

    public boolean verificarRequisicao(String metodo, String pathComQuery, String timestamp, String idempotencyKey,
                                       byte[] corpo, String assinatura) {
        return timestampDentroDaJanela(timestamp)
                && confere(assinarRequisicao(metodo, pathComQuery, timestamp, idempotencyKey, corpo), assinatura);
    }

    /** {@code assinaturaRequisicao} nula entra como "" (requisição que chegou sem X-Signature). */
    public String assinarResposta(int status, String timestamp, String assinaturaRequisicao, byte[] corpo) {
        return hmac(linhas(Integer.toString(status), timestamp, nuloComoVazio(assinaturaRequisicao),
                sha256Hex(corpo)));
    }

    public boolean verificarResposta(int status, String timestamp, String assinaturaRequisicao, byte[] corpo,
                                     String assinatura) {
        return confere(assinarResposta(status, timestamp, assinaturaRequisicao, corpo), assinatura);
    }

    public boolean timestampDentroDaJanela(String timestamp) {
        if (timestamp == null || !timestamp.matches("-?\\d{1,18}")) {
            return false;
        }
        long diferenca = Math.abs(clock.instant().getEpochSecond() - Long.parseLong(timestamp));
        return diferenca <= tolerancia.toSeconds();
    }

    public static String stringCanonicaOperacao(String beneficiarioId, List<String> parcelas, String credor,
                                                String banco, String agencia, String conta) {
        String ordenadas = String.join(",", parcelas.stream().sorted().toList());
        return String.join("|", beneficiarioId, ordenadas, credor, banco, agencia, conta);
    }

    public String assinarOperacao(String stringCanonica) {
        return hmac(stringCanonica);
    }

    public boolean verificarOperacao(String stringCanonica, String assinatura) {
        return confere(assinarOperacao(stringCanonica), assinatura);
    }

    private static String linhas(String... partes) {
        return String.join(String.valueOf(SEPARADOR), partes);
    }

    private String hmac(String texto) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(chave);
            return Base64.getEncoder().encodeToString(mac.doFinal(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponível", e);
        }
    }

    /** Compara os bytes decodificados em tempo constante; Base64 inválido nunca confere. */
    private static boolean confere(String esperada, String recebida) {
        if (recebida == null || recebida.isEmpty()) {
            return false;
        }
        try {
            return MessageDigest.isEqual(Base64.getDecoder().decode(esperada), Base64.getDecoder().decode(recebida));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String nuloComoVazio(String valor) {
        return valor != null ? valor : "";
    }
}
