package com.kova.shared.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.shared.web.WebConfig;
import com.kova.support.PermitAllSecurity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Every error has the same Problem Details shape with {@code code} and {@code requestId}. */
@WebMvcTest(controllers = ErrorFormatTest.ErrorTestController.class)
@Import({ErrorFormatTest.ErrorTestController.class, WebConfig.class, PermitAllSecurity.class})
@ActiveProfiles("api")
class ErrorFormatTest {

    @Autowired
    MockMvcTester mvc;

    @RestController
    @RequestMapping("/test/errors")
    static class ErrorTestController {

        record Body(@NotBlank String name, @Positive int qty) {
        }

        @GetMapping("/kova")
        void kova() {
            throw KovaException.notFound("ORDER_NOT_FOUND", "No order with that reference.");
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("database password is hunter2");
        }

        @PostMapping("/validate")
        void validate(@Valid @RequestBody Body body) {
        }
    }

    @Test
    void businessErrorUsesItsCodeAndStatus() {
        MvcTestResult result = mvc.get().uri("/test/errors/kova").header("X-Request-Id", "req-12345678").exchange();

        assertThat(result).hasStatus(404).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).headers().hasValue("X-Request-Id", "req-12345678");
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ORDER_NOT_FOUND");
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("No order with that reference.");
        assertThat(result).bodyJson().extractingPath("$.requestId").isEqualTo("req-12345678");
    }

    @Test
    void unexpectedErrorHidesInternals() throws Exception {
        MvcTestResult result = mvc.get().uri("/test/errors/boom").exchange();

        assertThat(result).hasStatus(500);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INTERNAL_ERROR");
        assertThat(result.getResponse().getContentAsString()).doesNotContain("hunter2");
    }

    @Test
    void validationErrorListsFields() {
        MvcTestResult result = mvc.post().uri("/test/errors/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"qty\":0}")
                .exchange();

        assertThat(result).hasStatus(400);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("VALIDATION_FAILED");
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactlyInAnyOrder("name", "qty");
    }

    @Test
    void unknownJsonFieldIsRejected() {
        MvcTestResult result = mvc.post().uri("/test/errors/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"rice\",\"qty\":1,\"price\":1}")
                .exchange();

        assertThat(result).hasStatus(400);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("BAD_REQUEST");
        assertThat(result).bodyJson().extractingPath("$.requestId").isNotNull();
    }

    @Test
    void unknownRouteIsProblemJsonToo() {
        MvcTestResult result = mvc.get().uri("/nope").exchange();

        assertThat(result).hasStatus(404);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
    }
}
