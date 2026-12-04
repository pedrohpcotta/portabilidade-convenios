package br.com.portabilidade.application.port.out.central;

import java.util.List;

/**
 * Contrato da Central de Convênios (04) visto pela aplicação. Toda falha sai como
 * {@link CentralIntegracaoException}, já classificada como retentável ou não (06 §4).
 */
public interface CentralConveniosPort {

    List<ConvenioCentral> listarConvenios();

    AutorizacaoCentral registrarAutorizacao(String beneficiarioId, String convenioId);

    List<ParcelaCentral> consultarAgenda(String beneficiarioId);

    /** Envia com {@code Idempotency-Key = envio.idempotencyKey()} (o id da operação), em toda tentativa. */
    EnvioAceito enviarOperacao(EnvioOperacao envio);

    StatusCentral consultarStatus(String protocolo);
}
