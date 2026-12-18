package com.kova.support;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Tiny HTTP client for integration tests: never throws on 4xx/5xx, so tests can assert on errors. */
public class Api {

    public record Response(int status, @Nullable JsonNode body, HttpHeaders headers) {

        public String text(String field) {
            return body.get(field).asString();
        }

        public String code() {
            return text("code");
        }
    }

    private final RestClient http;

    public Api(int port) {
        this.http = RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    public Response get(String path, @Nullable String token) {
        return call(HttpMethod.GET, path, null, token);
    }

    public Response post(String path, @Nullable Object body, @Nullable String token) {
        return call(HttpMethod.POST, path, body, token);
    }

    public Response post(String path, @Nullable Object body) {
        return post(path, body, null);
    }

    public Response patch(String path, Object body, @Nullable String token) {
        return call(HttpMethod.PATCH, path, body, token);
    }

    public Response put(String path, Object body, @Nullable String token) {
        return call(HttpMethod.PUT, path, body, token);
    }

    public Response delete(String path, @Nullable String token) {
        return call(HttpMethod.DELETE, path, null, token);
    }

    private Response call(HttpMethod method, String path, @Nullable Object body, @Nullable String token) {
        RestClient.RequestBodySpec spec = http.method(method).uri(path);
        if (token != null) {
            spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            spec.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        ResponseEntity<JsonNode> response = spec.retrieve()
                .onStatus(status -> true, (req, res) -> {
                })
                .toEntity(JsonNode.class);
        return new Response(response.getStatusCode().value(), response.getBody(), response.getHeaders());
    }
}
