package com.kova;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the API contract to {@code docs/api/openapi.json}. The frontend generates its TypeScript types
 * from that file ({@code pnpm gen:api}). CI fails if the committed file differs from what the code
 * produces, so the contract and the code cannot drift apart (SYSTEM.md §18).
 */
class OpenApiSpecIT extends IntegrationTest {

    static final Path SPEC = Path.of("..", "docs", "api", "openapi.json");

    @Test
    void writesTheOpenApiSpec() throws IOException {
        JsonNode spec = RestClient.create("http://localhost:" + port).get().uri("/v3/api-docs")
                .retrieve().body(JsonNode.class);
        assertThat(spec.get("paths").has("/api/v1/auth/login")).isTrue();

        // Stable output: sorted keys, no server URL (it contains the random test port).
        ((tools.jackson.databind.node.ObjectNode) spec).remove("servers");
        JsonMapper pretty = JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .build();
        Object sorted = pretty.treeToValue(spec, Object.class);
        Files.createDirectories(SPEC.getParent());
        Files.writeString(SPEC, pretty.writeValueAsString(sorted) + "\n");
    }
}
