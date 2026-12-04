package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.domain.autorizacao.StatusAutorizacao;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Tabela {@code autorizacao} (V1). */
@Entity
@Table(name = "autorizacao")
class AutorizacaoEntity {

    @Id
    UUID id;

    @Column(name = "beneficiario_id", nullable = false)
    String beneficiarioId;

    @Column(name = "convenio_id", nullable = false)
    String convenioId;

    @Column(name = "autorizacao_central_id", nullable = false)
    String autorizacaoCentralId;

    @Column(name = "termo_versao", nullable = false)
    String termoVersao;

    @Column(name = "aceito_em", nullable = false)
    Instant aceitoEm;

    @Column(nullable = false)
    String canal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    StatusAutorizacao status;

    protected AutorizacaoEntity() {
    }
}
