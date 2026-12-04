package br.com.centralconvenios.mock.simulation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

class CenarioDeterministicoTest {

    @ParameterizedTest
    @CsvSource({
            "REJ001, REJ",
            "INDISP42, INDISP",
            "TIMEOUT7, TIMEOUT",
            "LENTO, LENTO",
            "RECUSA1, RECUSA",
            "INVALIDA3, INVALIDA",
            "12345678900, NENHUM",
            "rej001, NENHUM",
            "XREJ, NENHUM"
    })
    void deveResolverOCenarioPeloPrefixo(String beneficiarioId, CenarioDeterministico esperado) {
        assertThat(CenarioDeterministico.de(beneficiarioId)).isEqualTo(esperado);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void deveTratarBeneficiarioAusenteComoSemCenario(String beneficiarioId) {
        assertThat(CenarioDeterministico.de(beneficiarioId)).isEqualTo(CenarioDeterministico.NENHUM);
    }
}
