package br.com.portabilidade.domain.operacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

/** CA-03.5: banco 3 dígitos, agência 4 dígitos, conta 1–12 dígitos + "-" + DV; máscara *****-DV. */
class ContaRecebimentoTest {

    @ParameterizedTest
    @CsvSource({"341, 1234, 56789-0", "001, 0001, 1-9", "237, 9999, 123456789012-3"})
    void deveAceitarContasValidas(String banco, String agencia, String conta) {
        assertThat(new ContaRecebimento(banco, agencia, conta).conta()).isEqualTo(conta);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "34, 1234, 56789-0", "3410, 1234, 56789-0", "34a, 1234, 56789-0",
            "341, 123, 56789-0", "341, 12345, 56789-0",
            "341, 1234, 567890", "341, 1234, -0", "341, 1234, 1234567890123-0", "341, 1234, 56789-01", "341, 1234, 56789-X",
            "NULL, 1234, 56789-0", "341, NULL, 56789-0", "341, 1234, NULL"})
    void deveRecusarContasInvalidas(String banco, String agencia, String conta) {
        assertThatThrownBy(() -> new ContaRecebimento(banco, agencia, conta))
                .isInstanceOf(ContaRecebimentoInvalidaException.class);
    }

    @Test
    void deveMascararAContaMantendoSoODigitoVerificador() {
        ContaRecebimento conta = new ContaRecebimento("341", "1234", "56789-0");

        assertThat(conta.mascarada()).isEqualTo("*****-0");
        assertThat(conta.toString()).doesNotContain("56789").contains("*****-0");
    }
}
