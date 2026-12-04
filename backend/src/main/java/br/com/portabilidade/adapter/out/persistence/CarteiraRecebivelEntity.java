package br.com.portabilidade.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Tabela {@code carteira_recebivel} (V4). */
@Entity
@Table(name = "carteira_recebivel")
class CarteiraRecebivelEntity {

    @Id
    UUID id;

    @Column(name = "parcela_id", nullable = false)
    String parcelaId;

    @Column(name = "operacao_id", nullable = false)
    UUID operacaoId;

    @Column(name = "beneficiario_id", nullable = false)
    String beneficiarioId;

    @Column(name = "convenio_id", nullable = false)
    String convenioId;

    @Column(nullable = false, precision = 15, scale = 2)
    BigDecimal valor;

    @Column(name = "data_desconto", nullable = false)
    LocalDate dataDesconto;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "conta_banco", length = 3, nullable = false)
    String contaBanco;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "conta_agencia", length = 4, nullable = false)
    String contaAgencia;

    @Column(name = "conta_numero", nullable = false)
    String contaNumero;

    @Column(name = "incluida_em", nullable = false)
    Instant incluidaEm;

    protected CarteiraRecebivelEntity() {
    }
}
