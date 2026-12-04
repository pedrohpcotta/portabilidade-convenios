package br.com.portabilidade.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Swagger UI em /swagger-ui.html; documento em /v3/api-docs (spec 05). */
@Configuration
class OpenApiConfig {

    @Bean
    OpenAPI portabilidadeOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Plataforma de Portabilidade de Convênios")
                .version("v1")
                .description("Orquestra a portabilidade de parcelas consignadas junto à Central de Convênios. "
                        + "Erros em ProblemDetail (RFC 9457) com `code` e `correlationId`; "
                        + "POST /operacoes exige o header Idempotency-Key (UUID)."));
    }
}
