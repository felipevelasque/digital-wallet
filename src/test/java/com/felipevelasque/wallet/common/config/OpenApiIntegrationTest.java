package com.felipevelasque.wallet.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The build breaks if the documentation stops being generated or drifts from the security rules. */
@IntegrationTest
class OpenApiIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void documentIsPublicAndListsEveryEndpoint() {
        MvcTestResult result = apiDocs();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.paths").asMap().containsOnlyKeys(
                "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/accounts/me",
                "/api/v1/accounts/me/statement", "/api/v1/deposits", "/api/v1/transfers",
                "/api/v1/transfers/{id}", "/api/v1/transfers/{id}/reversal",
                "/api/v1/transfers/daily-limit");
    }

    @Test
    void bearerTokenIsRequiredExceptForRegisterAndLogin() {
        MvcTestResult result = apiDocs();

        assertThat(result).bodyJson().extractingPath("$.components.securitySchemes.bearerAuth.scheme")
                .isEqualTo("bearer");
        assertThat(result).bodyJson().extractingPath("$.security[0].bearerAuth").asArray().isEmpty();
        assertThat(result).bodyJson().extractingPath("$.paths['/api/v1/auth/login'].post.security")
                .asArray().isEmpty();
        assertThat(result).bodyJson().extractingPath("$.paths['/api/v1/auth/register'].post.security")
                .asArray().isEmpty();
        // No own security: it inherits the global bearer requirement.
        assertThat(result).bodyJson().doesNotHavePath("$.paths['/api/v1/transfers'].post.security");
    }

    @Test
    void moneyMovingPostsRequireIdempotencyKeyAndReturn201() {
        MvcTestResult result = apiDocs();

        for (String path : new String[] {"/api/v1/deposits", "/api/v1/transfers"}) {
            String operation = "$.paths['" + path + "'].post";
            assertThat(result).bodyJson().extractingPath(operation + ".parameters[?(@.name == 'Idempotency-Key')].required")
                    .asArray().containsExactly(true);
            assertThat(result).bodyJson().extractingPath(operation + ".responses").asMap()
                    .containsKey("201").doesNotContainKey("200");
        }
    }

    @Test
    void errorsAreDocumentedAsProblemDetails() {
        MvcTestResult result = apiDocs();

        assertThat(result).bodyJson()
                .extractingPath("$.paths['/api/v1/transfers'].post.responses['422'].content['application/problem+json'].schema.$ref")
                .isEqualTo("#/components/schemas/Problem");
        assertThat(result).bodyJson()
                .extractingPath("$.paths['/api/v1/accounts/me'].get.responses['401'].content['application/problem+json'].schema.$ref")
                .isEqualTo("#/components/schemas/Problem");
        assertThat(result).bodyJson().extractingPath("$.components.schemas.Problem.properties").asMap()
                .containsKeys("code", "detail", "status", "timestamp", "errors");
    }

    @Test
    void swaggerUiIsPublic() {
        assertThat(mvc.get().uri("/swagger-ui/index.html").exchange()).hasStatus(HttpStatus.OK);
    }

    private MvcTestResult apiDocs() {
        return mvc.get().uri("/v3/api-docs").exchange();
    }
}
