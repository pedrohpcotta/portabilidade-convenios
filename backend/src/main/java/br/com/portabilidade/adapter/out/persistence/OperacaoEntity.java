package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.domain.operacao.StatusOperacao;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Tabela {@code operacao} (V2). Só o {@link OperacaoMapper} lê e escreve os campos. */
@Entity
@Table(name = "operacao")
class OperacaoEntity {

    @Id
    UUID id;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    String idempotencyKey;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "request_hash", length = 64, nullable = false, updatable = false)
    String requestHash;

    @Column(name = "beneficiario_id", nullable = false, updatable = false)
    String beneficiarioId;

    @Column(name = "credor_cessionario", nullable = false, updatable = false)
    String credorCessionario;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "conta_banco", length = 3, nullable = false, updatable = false)
    String contaBanco;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "conta_agencia", length = 4, nullable = false, updatable = false)
    String contaAgencia;

    @Column(name = "conta_numero", nullable = false, updatable = false)
    String contaNumero;

    String protocolo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    StatusOperacao status;

    @Column(name = "motivo_rejeicao")
    String motivoRejeicao;

    @Column(name = "tentativas_envio", nullable = false)
    int tentativasEnvio;

    @Column(name = "tentativas_consulta", nullable = false)
    int tentativasConsulta;

    @Column(name = "proxima_tentativa_em")
    Instant proximaTentativaEm;

    @Column(name = "prazo_consulta_ate")
    Instant prazoConsultaAte;

    @Column(name = "criada_em", nullable = false, updatable = false)
    Instant criadaEm;

    @Column(name = "atualizada_em", nullable = false)
    Instant atualizadaEm;

    /** Wrapper: nulo = entidade nova (persist, não merge). */
    @Version
    Long version;

    @OneToMany(mappedBy = "operacao", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id.parcelaId")
    @BatchSize(size = 100) // painel: carrega as parcelas da página em lote, sem N+1
    List<OperacaoParcelaEntity> parcelas = new ArrayList<>();

    protected OperacaoEntity() {
    }
}
