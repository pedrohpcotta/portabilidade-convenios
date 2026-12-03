package br.com.centralconvenios.mock.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Assinatura HMAC-SHA256 do contrato da Central (04-central-contract.md §Assinatura, ADR-0007).
 * Duplicado de propósito no backend (ADR-0003): as organizações só compartilham o contrato.
 */
public final class HmacSigner {

    private static final String ALGORITMO = "HmacSHA256";

    private final SecretKeySpec chave;
    private final Clock clock;
    private final long toleranciaSegundos;

    public HmacSigner(byte[] secret, Clock clock, Duration tolerancia) {
        Objects.requireNonNull(secret, "secret");
        if (secret.length == 0) {
            throw new IllegalArgumentException("secret HMAC não pode ser vazio");
        }
        this.chave = new SecretKeySpec(secret.clone(), ALGORITMO);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.toleranciaSegundos = Objects.requireNonNull(tolerancia, "tolerancia").toSeconds();
    }

    public static String sha256Hex(byte[] corpo) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(corpo == null ? new byte[0] : corpo));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 indisponível na JVM", e);
        }
    }

    public String assinarRequisicao(String metodo, String pathComQuery, String timestamp,
                                    String idempotencyKey, byte[] corpo) {
        return hmacBase64(metodo + "\n"
                + pathComQuery + "\n"
                + timestamp + "\n"
                + vazioSeNulo(idempotencyKey) + "\n"
                + sha256Hex(corpo));
    }

    /** Verifica a assinatura (tempo constante) e a janela do timestamp. */
    public boolean verificarRequisicao(String metodo, String pathComQuery, String timestamp,
                                       String idempotencyKey, byte[] corpo, String assinatura) {
        if (!timestampDentroDaJanela(timestamp)) {
            return false;
        }
        return iguaisEmTempoConstante(assinarRequisicao(metodo, pathComQuery, timestamp, idempotencyKey, corpo),
                assinatura);
    }

    public boolean timestampDentroDaJanela(String timestamp) {
        if (timestamp == null || timestamp.isEmpty()) {
            return false;
        }
        try {
            long ts = Long.parseLong(timestamp);
            return Math.abs(clock.instant().getEpochSecond() - ts) <= toleranciaSegundos;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** {@code assinaturaRequisicao} nula ou ausente é assinada como "" (D5). */
    public String assinarResposta(int status, String timestamp, String assinaturaRequisicao, byte[] corpo) {
        return hmacBase64(status + "\n"
                + timestamp + "\n"
                + vazioSeNulo(assinaturaRequisicao) + "\n"
                + sha256Hex(corpo));
    }

    public boolean verificarResposta(int status, String timestamp, String assinaturaRequisicao,
                                     byte[] corpo, String assinatura) {
        return iguaisEmTempoConstante(assinarResposta(status, timestamp, assinaturaRequisicao, corpo), assinatura);
    }

    /** Campos de negócio da operação, com as parcelas ordenadas (04 §Campo assinatura). */
    public static String stringCanonicaOperacao(String beneficiarioId, List<String> parcelas, String credorCessionario,
                                                String banco, String agencia, String conta) {
        return beneficiarioId + "|"
                + String.join(",", parcelas.stream().sorted().toList()) + "|"
                + credorCessionario + "|"
                + banco + "|"
                + agencia + "|"
                + conta;
    }

    public String assinarOperacao(String stringCanonica) {
        return hmacBase64(stringCanonica);
    }

    public boolean verificarOperacao(String stringCanonica, String assinatura) {
        return iguaisEmTempoConstante(assinarOperacao(stringCanonica), assinatura);
    }

    private String hmacBase64(String texto) {
        try {
            Mac mac = Mac.getInstance(ALGORITMO);
            mac.init(chave);
            return Base64.getEncoder().encodeToString(mac.doFinal(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponível na JVM", e);
        }
    }

    private static boolean iguaisEmTempoConstante(String esperadaBase64, String recebidaBase64) {
        if (recebidaBase64 == null) {
            return false;
        }
        byte[] recebida;
        try {
            recebida = Base64.getDecoder().decode(recebidaBase64);
        } catch (IllegalArgumentException e) {
            return false;
        }
        return MessageDigest.isEqual(Base64.getDecoder().decode(esperadaBase64), recebida);
    }

    private static String vazioSeNulo(String valor) {
        return valor == null ? "" : valor;
    }
}
