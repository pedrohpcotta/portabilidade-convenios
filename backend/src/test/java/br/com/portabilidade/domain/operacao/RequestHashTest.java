package br.com.portabilidade.domain.operacao;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** U-05 — ordem das parcelas não altera o hash; mudar a conta altera. */
class RequestHashTest {

    private static final ContaRecebimento CONTA = new ContaRecebimento("341", "1234", "56789-0");

    @Test
    void ordemDasParcelasNaoAlteraOHash() {
        assertThat(RequestHash.calcular("123", List.of("PAR-2", "PAR-1"), CONTA))
                .isEqualTo(RequestHash.calcular("123", List.of("PAR-1", "PAR-2"), CONTA));
    }

    @Test
    void mudarAContaOuOBeneficiarioOuAsParcelasAlteraOHash() {
        String base = RequestHash.calcular("123", List.of("PAR-1"), CONTA);

        assertThat(RequestHash.calcular("123", List.of("PAR-1"), new ContaRecebimento("341", "1234", "56789-1")))
                .isNotEqualTo(base);
        assertThat(RequestHash.calcular("123", List.of("PAR-1"), new ContaRecebimento("237", "1234", "56789-0")))
                .isNotEqualTo(base);
        assertThat(RequestHash.calcular("124", List.of("PAR-1"), CONTA)).isNotEqualTo(base);
        assertThat(RequestHash.calcular("123", List.of("PAR-1", "PAR-3"), CONTA)).isNotEqualTo(base);
    }

    /** Vetor conhecido: printf '123|PAR-1,PAR-2|341|1234|56789-0' | shasum -a 256 */
    @Test
    void deveSeguirAStringCanonicaDaSpec() {
        assertThat(RequestHash.calcular("123", List.of("PAR-2", "PAR-1"), CONTA))
                .hasSize(64)
                .isEqualTo(VETOR);
    }

    private static final String VETOR = "cd0dcd64d3d3f594f9a0f76d884efd233ca7ef8dc61996576b9bd6c1653da6ae";
}
