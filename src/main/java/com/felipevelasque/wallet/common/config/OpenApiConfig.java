package com.felipevelasque.wallet.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.DateTimeSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Code-first: the document is generated from the controllers, so it cannot drift from them (ADR 23). */
@Configuration
public class OpenApiConfig {

    public static final String BEARER_SCHEME = "bearerAuth";
    private static final String PROBLEM_SCHEMA = "Problem";
    private static final String PROBLEM_JSON = "application/problem+json";

    @Bean
    OpenAPI walletOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Digital Wallet API")
                        .version("v1")
                        .description("""
                                A mini Pix backed by a double-entry ledger. Log in, copy the accessToken \
                                into Authorize, and send a fresh UUID as Idempotency-Key on every deposit \
                                or transfer. Errors follow Problem Details (RFC 9457) with a stable `code`."""))
                // Deny by default, like SecurityConfig: public operations opt out with @SecurityRequirements.
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }

    /**
     * Controllers declare only the status and the error codes; the Problem body is attached here
     * once. Replaced, not just filled in: springdoc copies the success type into every
     * {@code @ApiResponse} of a method, so a 422 would claim to return a TransferResponse. The
     * schema is registered here too: springdoc drops unreferenced schemas before customizers run.
     */
    @Bean
    OpenApiCustomizer problemDetailsForErrors() {
        return openApi -> {
            openApi.getComponents().addSchemas(PROBLEM_SCHEMA, problemSchema());
            openApi.getPaths().values().forEach(path ->
                    path.readOperations().forEach(operation -> documentErrors(openApi, operation)));
        };
    }

    private static void documentErrors(OpenAPI openApi, Operation operation) {
        ApiResponses responses = operation.getResponses();
        if (requiresToken(openApi, operation)) {
            responses.computeIfAbsent("401", code -> new ApiResponse()
                    .description("UNAUTHORIZED: missing, expired or invalid token."));
        }
        if (operation.getRequestBody() != null || operation.getParameters() != null) {
            responses.computeIfAbsent("400", code -> new ApiResponse()
                    .description("VALIDATION_ERROR: one entry per invalid field in `errors`."));
        }
        responses.forEach((code, response) -> {
            if (!code.startsWith("2")) {
                response.content(new Content().addMediaType(PROBLEM_JSON,
                        new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM_SCHEMA))));
            }
        });
    }

    private static boolean requiresToken(OpenAPI openApi, Operation operation) {
        return operation.getSecurity() == null ? !openApi.getSecurity().isEmpty() : !operation.getSecurity().isEmpty();
    }

    /** Spring's ProblemDetail plus the properties GlobalExceptionHandler adds (ADR 9). */
    private static Schema<?> problemSchema() {
        return new ObjectSchema()
                .addProperty("type", new StringSchema().example("about:blank"))
                .addProperty("title", new StringSchema().example("Unprocessable Content"))
                .addProperty("status", new IntegerSchema().example(422))
                .addProperty("detail", new StringSchema().example("Insufficient balance."))
                .addProperty("instance", new StringSchema().example("/api/v1/transfers"))
                .addProperty("code", new StringSchema().example("INSUFFICIENT_BALANCE")
                        .description("Stable error code; clients should branch on it, not on `detail`."))
                .addProperty("timestamp", new DateTimeSchema())
                .addProperty("errors", new ArraySchema()
                        .description("Only for VALIDATION_ERROR.")
                        .items(new ObjectSchema()
                                .addProperty("field", new StringSchema().example("amount"))
                                .addProperty("message", new StringSchema().example("must be greater than 0"))));
    }
}
