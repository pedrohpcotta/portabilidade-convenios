package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * T4.1 — o enum {@link ErrorCode} é o catálogo da spec 05 (§Catálogo de códigos): mesmos códigos, nos dois sentidos,
 * e mesmo status HTTP. A tabela é lida da própria spec, então mudar um lado sem o outro quebra o build.
 */
class ErrorCodeCatalogoTest {

    private static final Path SPEC = Path.of("..", "specs", "05-backend-api.md");
    private static final Pattern LINHA = Pattern.compile("^\\|\\s*([A-Z_ /]+?)\\s*\\|\\s*(\\d{3})\\s*\\|\\s*$");

    private static Map<String, Integer> catalogoDaSpec;

    @BeforeAll
    static void lerCatalogo() throws IOException {
        List<String> linhas = Files.readAllLines(SPEC);
        int inicio = linhas.indexOf("### Catálogo de códigos (enum `ErrorCode`)");
        assertThat(inicio).as("seção do catálogo na spec 05").isNotNegative();
        catalogoDaSpec = new LinkedHashMap<>();
        for (String linha : linhas.subList(inicio + 1, linhas.size())) {
            if (linha.startsWith("#")) {
                break;
            }
            Matcher m = LINHA.matcher(linha);
            if (m.matches()) {
                for (String code : m.group(1).split("/")) {
                    catalogoDaSpec.put(code.trim(), Integer.valueOf(m.group(2)));
                }
            }
        }
        assertThat(catalogoDaSpec).as("códigos lidos da spec").hasSizeGreaterThan(10);
    }

    @Test
    void naoExisteCodigoDaSpecSemEnum() {
        List<String> doEnum = Arrays.stream(ErrorCode.values()).map(Enum::name).toList();
        assertThat(doEnum).containsAll(catalogoDaSpec.keySet());
    }

    @Test
    void naoExisteEnumForaDaSpec() {
        assertThat(catalogoDaSpec.keySet())
                .containsAll(Arrays.stream(ErrorCode.values()).map(Enum::name).collect(Collectors.toSet()));
    }

    @ParameterizedTest
    @EnumSource(ErrorCode.class)
    void todoCodigoTemOStatusHttpDaSpec(ErrorCode code) {
        assertThat(code.status()).as("status de %s", code).isNotNull();
        assertThat(code.status().value()).as("status de %s", code).isEqualTo(catalogoDaSpec.get(code.name()));
    }

    @ParameterizedTest
    @EnumSource(ErrorCode.class)
    void todoCodigoTemTituloETypeProprios(ErrorCode code) {
        assertThat(code.titulo()).isNotBlank();
        assertThat(code.type().toString())
                .isEqualTo("https://portabilidade.local/erros/" + code.name().toLowerCase().replace('_', '-'));
    }
}
