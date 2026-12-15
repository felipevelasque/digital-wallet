package com.felipevelasque.wallet.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.felipevelasque.wallet.common.exception.BusinessRuleException;
import com.felipevelasque.wallet.common.exception.ConflictException;
import com.felipevelasque.wallet.common.exception.ForbiddenException;
import com.felipevelasque.wallet.common.exception.InvalidRequestException;
import com.felipevelasque.wallet.common.exception.ResourceNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Security filters are off: this test is about the error format; authentication has its own tests. */
@WebMvcTest(controllers = GlobalExceptionHandlerTest.FakeController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandlerTest.FakeController.class, GlobalExceptionHandlerTest.Observability.class})
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void notFoundBecomes404() {
        MvcTestResult result = mvc.get().uri("/fake/not-found").exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("USER_NOT_FOUND");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("User not found.");
        // Spring Framework 7.1 no longer sets instance to the request path (ADR 26).
        assertThat(result).bodyJson().doesNotHavePath("$.instance");
        assertThat(result).bodyJson().extractingPath("$.timestamp").isNotNull();
    }

    @Test
    void invalidRequestBecomes400() {
        MvcTestResult result = mvc.get().uri("/fake/invalid-request").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("IDEMPOTENCY_KEY_REQUIRED");
    }

    @Test
    void conflictBecomes409() {
        MvcTestResult result = mvc.get().uri("/fake/conflict").exchange();

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("EMAIL_ALREADY_REGISTERED");
    }

    @Test
    void forbiddenBecomes403() {
        MvcTestResult result = mvc.get().uri("/fake/forbidden").exchange();

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ONLY_PAYEE_CAN_REVERSE");
    }

    @Test
    void businessRuleBecomes422() {
        MvcTestResult result = mvc.get().uri("/fake/business-rule").exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INSUFFICIENT_BALANCE");
    }

    @Test
    void domainRejectionsAreCountedByCode() {
        double before = rejections("INSUFFICIENT_BALANCE");

        mvc.get().uri("/fake/business-rule").exchange();

        assertThat(rejections("INSUFFICIENT_BALANCE")).isEqualTo(before + 1);
    }

    @Test
    void noTraceIdWithoutAnActiveSpan() {
        MvcTestResult result = mvc.get().uri("/fake/business-rule").exchange();

        assertThat(result).bodyJson().doesNotHavePath("$.traceId");
    }

    @Test
    void invalidFieldsBecome400WithOneErrorPerField() {
        MvcTestResult result = mvc.post().uri("/fake/validation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "", "amount": -5}
                        """)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("VALIDATION_ERROR");
        assertThat(result).bodyJson().extractingPath("$.errors.length()").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.errors[?(@.field == 'name')].message")
                .asArray().containsExactly("must not be blank");
        assertThat(result).bodyJson().extractingPath("$.errors[?(@.field == 'amount')].message")
                .asArray().containsExactly("must be greater than 0");
    }

    @Test
    void invalidQueryParameterBecomes400WithTheSameShape() {
        MvcTestResult result = mvc.get().uri("/fake/param-validation?size=101").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("VALIDATION_ERROR");
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("size");
        assertThat(result).bodyJson().extractingPath("$.errors[0].message")
                .isEqualTo("must be less than or equal to 100");
    }

    @Test
    void malformedJsonBecomes400() {
        MvcTestResult result = mvc.post().uri("/fake/validation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ not json")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("BAD_REQUEST");
    }

    @Test
    void wrongHttpMethodBecomes405() {
        MvcTestResult result = mvc.delete().uri("/fake/not-found").exchange();

        assertThat(result).hasStatus(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("METHOD_NOT_ALLOWED");
    }

    @Test
    void unexpectedErrorBecomes500WithoutLeakingDetails() {
        MvcTestResult result = mvc.get().uri("/fake/unexpected").exchange();

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("An unexpected error occurred.");
        assertThat(result).bodyText().doesNotContain("db-password");
    }

    private double rejections(String code) {
        var counter = meterRegistry.find(GlobalExceptionHandler.REJECTIONS_METRIC).tag("code", code).counter();
        return counter == null ? 0 : counter.count();
    }

    /** The slice has no tracing or metrics auto-configuration. */
    @TestConfiguration
    static class Observability {

        @Bean
        Tracer tracer() {
            return Tracer.NOOP;
        }

        @Bean
        MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }

    // ----- fake controller used only by this test -----

    record FakeRequest(@NotBlank String name, @Positive BigDecimal amount) {
    }

    @RestController
    static class FakeController {

        @GetMapping("/fake/not-found")
        void notFound() {
            throw new ResourceNotFoundException("USER_NOT_FOUND", "User not found.");
        }

        @GetMapping("/fake/invalid-request")
        void invalidRequest() {
            throw new InvalidRequestException("IDEMPOTENCY_KEY_REQUIRED", "The Idempotency-Key header is required.");
        }

        @GetMapping("/fake/conflict")
        void conflict() {
            throw new ConflictException("EMAIL_ALREADY_REGISTERED", "E-mail already registered.");
        }

        @GetMapping("/fake/forbidden")
        void forbidden() {
            throw new ForbiddenException("ONLY_PAYEE_CAN_REVERSE", "Only the payee can reverse a transfer.");
        }

        @GetMapping("/fake/business-rule")
        void businessRule() {
            throw new BusinessRuleException("INSUFFICIENT_BALANCE", "Insufficient balance.");
        }

        @PostMapping("/fake/validation")
        void validation(@Valid @RequestBody FakeRequest request) {
        }

        @GetMapping("/fake/param-validation")
        void paramValidation(@RequestParam @Max(100) int size) {
        }

        @GetMapping("/fake/unexpected")
        void unexpected() {
            throw new IllegalStateException("connection failed: db-password=123");
        }
    }
}
