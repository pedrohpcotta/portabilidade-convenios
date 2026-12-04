package br.com.portabilidade.adapter.out.central;

import br.com.portabilidade.application.port.out.central.CentralErroClienteException;
import br.com.portabilidade.application.port.out.central.CentralIndisponivelException;
import br.com.portabilidade.application.port.out.central.CentralIntegracaoException;
import br.com.portabilidade.application.port.out.central.CentralRejeicaoException;
import br.com.portabilidade.application.port.out.central.CentralRespostaInvalidaException;
import br.com.portabilidade.application.port.out.central.CentralTimeoutException;
import br.com.portabilidade.application.port.out.central.StatusCentral;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;

/**
 * Tabela de erros da 06 §4, com os detalhes de D25 (Retry-After), D26 (status não previstos) e D28 (transporte).
 * Também concentra a leitura do corpo, para que JSON malformado e campo obrigatório ausente virem sempre
 * {@link CentralRespostaInvalidaException}.
 */
public final class CentralErrorMapper {

    private static final Logger log = LoggerFactory.getLogger(CentralErrorMapper.class);
    private static final Pattern SEGUNDOS = Pattern.compile("\\d{1,9}");
    private static final String AUTORIZACAO_NAO_ENCONTRADA = "AUTORIZACAO_NAO_ENCONTRADA";

    private final ObjectMapper json;

    public CentralErrorMapper(ObjectMapper json) {
        this.json = Objects.requireNonNull(json, "json");
    }

    /** Status fora dos esperados pelo endpoint (a resposta já teve a assinatura verificada). */
    public CentralIntegracaoException deStatus(int status, HttpHeaders headers, byte[] corpo) {
        return switch (status) {
            case 500, 502, 503 -> new CentralIndisponivelException("Central indisponível (" + status + ")", status,
                    null, null);
            case 504 -> new CentralTimeoutException("Central respondeu 504 (timeout)", status, null);
            case 429 -> new CentralIndisponivelException("Central limitou a taxa (429)", status,
                    retryAfter(headers).orElse(null), null);
            case 422 -> codigo(corpo)
                    .<CentralIntegracaoException>map(c -> new CentralRejeicaoException(status, c.codigo(), c.mensagem()))
                    .orElseGet(() -> new CentralRespostaInvalidaException("422 sem código legível", status, null));
            case 403 -> codigo(corpo)
                    .filter(c -> AUTORIZACAO_NAO_ENCONTRADA.equals(c.codigo()))
                    .<CentralIntegracaoException>map(c -> new CentralRejeicaoException(status, c.codigo(), c.mensagem()))
                    .orElseGet(() -> erroCliente(status, corpo));
            case 400, 401, 404 -> erroCliente(status, corpo);
            default -> new CentralRespostaInvalidaException("Status não previsto da Central: " + status, status, null);
        };
    }

    /** Exceção de I/O do RestClient/HttpClient (procura a causa na cadeia inteira). */
    public CentralIntegracaoException deTransporte(Throwable falha) {
        for (Throwable t = falha; t != null; t = t.getCause()) {
            if (t instanceof CentralIntegracaoException jaMapeada) {
                return jaMapeada;
            }
        }
        for (Throwable t = falha; t != null; t = t.getCause()) {
            if (t instanceof HttpTimeoutException || t instanceof SocketTimeoutException) {
                return new CentralTimeoutException("Timeout na chamada à Central: " + t.getMessage(), null, falha);
            }
        }
        return new CentralIndisponivelException("Central inacessível: " + mensagemRaiz(falha), null, null, falha);
    }

    /** Retry-After em segundos inteiros não negativos; qualquer outro formato é ignorado (D25). */
    public Optional<Duration> retryAfter(HttpHeaders headers) {
        String valor = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (valor == null) {
            return Optional.empty();
        }
        String limpo = valor.trim();
        if (SEGUNDOS.matcher(limpo).matches()) {
            return Optional.of(Duration.ofSeconds(Long.parseLong(limpo)));
        }
        log.warn("Retry-After inválido da Central ignorado: '{}'", valor);
        return Optional.empty();
    }

    public StatusCentral.Pendente pendente(HttpHeaders headers, Duration baseDelay) {
        return new StatusCentral.Pendente(retryAfter(headers).orElse(baseDelay));
    }

    public <T> T ler(byte[] corpo, Class<T> tipo) {
        try {
            return exigirCorpo(json.readValue(corpo, tipo));
        } catch (IOException e) {
            throw jsonMalformado(e);
        }
    }

    public <T> T ler(byte[] corpo, TypeReference<T> tipo) {
        try {
            return exigirCorpo(json.readValue(corpo, tipo));
        } catch (IOException e) {
            throw jsonMalformado(e);
        }
    }

    public static String exigir(String valor, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new CentralRespostaInvalidaException("Campo obrigatório ausente na resposta da Central: " + campo,
                    null, null);
        }
        return valor;
    }

    public static <T> T exigir(T valor, String campo) {
        if (valor == null) {
            throw new CentralRespostaInvalidaException("Campo obrigatório ausente na resposta da Central: " + campo,
                    null, null);
        }
        return valor;
    }

    public static CentralRespostaInvalidaException assinaturaInvalida(String motivo) {
        return new CentralRespostaInvalidaException("Assinatura da resposta da Central inválida: " + motivo, null,
                null);
    }

    private CentralErroClienteException erroCliente(int status, byte[] corpo) {
        String codigo = codigo(corpo).map(CorpoErro::codigo).orElse(null);
        log.error("Central respondeu {} {}: provável bug ou configuração do backend", status, codigo);
        return new CentralErroClienteException(status, codigo);
    }

    private record CorpoErro(String codigo, String mensagem) {
    }

    private Optional<CorpoErro> codigo(byte[] corpo) {
        if (corpo == null || corpo.length == 0) {
            return Optional.empty();
        }
        try {
            JsonNode no = json.readTree(corpo);
            JsonNode codigo = no == null ? null : no.get("codigo");
            if (codigo == null || !codigo.isTextual() || codigo.asText().isBlank()) {
                return Optional.empty();
            }
            JsonNode mensagem = no.get("mensagem");
            return Optional.of(new CorpoErro(codigo.asText(), mensagem == null ? null : mensagem.asText()));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static <T> T exigirCorpo(T valor) {
        if (valor == null) {
            throw new CentralRespostaInvalidaException("Resposta da Central sem corpo", null, null);
        }
        return valor;
    }

    private static CentralRespostaInvalidaException jsonMalformado(IOException e) {
        return new CentralRespostaInvalidaException("JSON malformado na resposta da Central: "
                + e.getMessage(), null, e);
    }

    private static String mensagemRaiz(Throwable falha) {
        Throwable raiz = falha;
        while (raiz.getCause() != null) {
            raiz = raiz.getCause();
        }
        return raiz.getClass().getSimpleName() + (raiz.getMessage() == null ? "" : ": " + raiz.getMessage());
    }
}
