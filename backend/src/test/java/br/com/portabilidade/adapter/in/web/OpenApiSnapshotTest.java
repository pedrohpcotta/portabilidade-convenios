package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * D52 — o snapshot versionado do OpenAPI (frontend/openapi.json), de onde saem os tipos do frontend, é igual ao
 * documento que o backend serve. Mudou o contrato sem regenerar: este teste quebra.
 */
class OpenApiSnapshotTest extends ApiTestBase {

    private static final Path SNAPSHOT = Path.of("..", "frontend", "openapi.json");
    private static final Path ATUAL = Path.of("target", "openapi-atual.json");

    @Test
    void snapshotDoFrontendEIgualAoDocumentoServido() throws IOException {
        JsonNode servido = semServers(get("/v3/api-docs").corpo());
        Files.createDirectories(ATUAL.getParent());
        json.writerWithDefaultPrettyPrinter().writeValue(ATUAL.toFile(), servido);

        assertThat(SNAPSHOT).as("snapshot do OpenAPI no frontend").exists();
        JsonNode snapshot = json.readTree(SNAPSHOT.toFile());

        assertThat(snapshot)
                .as("frontend/openapi.json desatualizado: rode `npm run gen:api` no frontend com o backend no ar "
                        + "(ou copie backend/target/openapi-atual.json) e regenere os tipos")
                .isEqualTo(servido);
    }

    /** `servers` traz a porta do processo; não faz parte do contrato. */
    private static JsonNode semServers(JsonNode doc) {
        ObjectNode copia = doc.deepCopy();
        copia.remove("servers");
        return copia;
    }
}
