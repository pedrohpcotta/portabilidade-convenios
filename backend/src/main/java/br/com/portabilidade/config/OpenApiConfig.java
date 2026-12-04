package br.com.portabilidade.config;

import br.com.portabilidade.adapter.in.web.ErrorCode;
import br.com.portabilidade.adapter.in.web.MotivosRejeicao;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI em /swagger-ui.html; documento em /v3/api-docs (spec 05). O documento é a fonte dos tipos do frontend
 * (D52), então o customizer completa o que o springdoc não infere (D53, D54).
 */
@Configuration
class OpenApiConfig {

    private static final String PROBLEM_JSON = "application/problem+json";

    /**
     * D53: campos que podem vir {@code null} nas respostas. Todos os outros são sempre presentes e não nulos (o
     * Jackson serializa todos os campos dos records). {@code OpenApiDocumentacaoApiTest} confere contra respostas reais.
     */
    static final Map<String, Set<String>> ANULAVEIS = Map.of(
            "OperacaoResponse", Set.of("protocolo", "motivoRejeicao", "proximaTentativaEm"),
            "OperacaoResumoResponse", Set.of("protocolo"),
            "EventoResponse", Set.of("statusAnterior"),
            "ParcelaAgenda", Set.of("motivoInelegibilidade"));

    @Bean
    OpenAPI portabilidadeOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Plataforma de Portabilidade de Convênios")
                .version("v1")
                .description("Orquestra a portabilidade de parcelas consignadas junto à Central de Convênios. "
                        + "Erros em ProblemDetail (RFC 9457) com `code` e `correlationId`; "
                        + "POST /operacoes exige o header Idempotency-Key (UUID)."));
    }

    @Bean
    OpenApiCustomizer contratoParaOFrontend() {
        return openApi -> {
            Map<String, Schema> schemas = openApi.getComponents().getSchemas();
            schemas.forEach(OpenApiConfig::obrigatoriosEAnulaveis);
            schemas.put("ErroDeCampo", objeto(props("field", texto(), "message", texto()), List.of("field", "message")));
            schemas.put("ProblemDetail", problemDetail());
            schemas.put("MotivoRejeicao", texto().description("Motivos conhecidos de motivoRejeicao (D54)")
                    ._enum(new ArrayList<>(MotivosRejeicao.CONHECIDOS)));
            openApi.getPaths().values().forEach(path -> path.readOperations().forEach(OpenApiConfig::comErroPadrao));
        };
    }

    private static void obrigatoriosEAnulaveis(String nome, Schema<?> schema) {
        if (schema.getProperties() == null) {
            return;
        }
        schema.setRequired(new ArrayList<>(schema.getProperties().keySet()));
        for (String campo : ANULAVEIS.getOrDefault(nome, Set.of())) {
            Schema<?> propriedade = schema.getProperties().get(campo);
            if (propriedade == null) {
                throw new IllegalStateException("campo anulável inexistente no OpenAPI: " + nome + "." + campo);
            }
            Set<String> tipos = new LinkedHashSet<>();
            if (propriedade.getTypes() != null) {
                tipos.addAll(propriedade.getTypes());
            } else if (propriedade.getType() != null) {
                tipos.add(propriedade.getType());
            }
            tipos.add("null");
            propriedade.setTypes(tipos);
            if (propriedade.getEnum() != null) {
                List<Object> valores = new ArrayList<>(propriedade.getEnum());
                valores.add(null);
                ((Schema<Object>) propriedade).setEnum(valores);
            }
        }
    }

    private static Schema<?> problemDetail() {
        Map<String, Schema> props = props(
                "type", texto().format("uri"),
                "title", texto(),
                "status", new Schema<>().types(Set.of("integer")).format("int32"),
                "detail", texto(),
                "instance", texto(),
                "code", texto().description("Ausente nos erros do Spring MVC que não são da API (D40)")
                        ._enum(Arrays.stream(ErrorCode.values()).map(Enum::name).map(Object.class::cast).toList()),
                "correlationId", texto(),
                "errors", new Schema<>().types(Set.of("array"))
                        .items(new Schema<>().$ref("#/components/schemas/ErroDeCampo"))
                        .description("Só em VALIDACAO; nunca traz o valor rejeitado"));
        return objeto(props, List.of("type", "title", "status", "correlationId"))
                .description("Erro da API (RFC 9457), spec 05 §Erros");
    }

    private static void comErroPadrao(Operation operacao) {
        ApiResponses respostas = operacao.getResponses() == null ? new ApiResponses() : operacao.getResponses();
        respostas.addApiResponse("default", new ApiResponse().description("Erro (ProblemDetail)")
                .content(new Content().addMediaType(PROBLEM_JSON,
                        new MediaType().schema(new Schema<>().$ref("#/components/schemas/ProblemDetail")))));
        operacao.setResponses(respostas);
    }

    private static Schema<Object> texto() {
        return new Schema<>().types(Set.of("string"));
    }

    private static Schema<?> objeto(Map<String, Schema> props, List<String> required) {
        return new Schema<>().types(Set.of("object")).properties(props).required(required);
    }

    private static Map<String, Schema> props(Object... paresNomeSchema) {
        Map<String, Schema> props = new LinkedHashMap<>();
        for (int i = 0; i < paresNomeSchema.length; i += 2) {
            props.put((String) paresNomeSchema[i], (Schema) paresNomeSchema[i + 1]);
        }
        return props;
    }
}
