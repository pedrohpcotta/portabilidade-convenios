package br.com.portabilidade.domain.operacao;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Estado completo do agregado, imutável: usado para reconstituir a partir da persistência e como snapshot
 * (mapper domínio→JPA e testes de "estado intacto").
 */
public record DadosOperacao(UUID id, String idempotencyKey, String requestHash, String beneficiarioId,
                            List<ParcelaOperacao> parcelas, String credorCessionario,
                            ContaRecebimento contaRecebimento, String protocolo, StatusOperacao status,
                            String motivoRejeicao, int tentativasEnvio, int tentativasConsulta,
                            Instant proximaTentativaEm, Instant prazoConsultaAte, Instant criadaEm,
                            Instant atualizadaEm, long version) {

    public DadosOperacao {
        parcelas = List.copyOf(parcelas);
    }
}
