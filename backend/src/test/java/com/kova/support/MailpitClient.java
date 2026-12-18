package com.kova.support;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Reads the emails Kova sent, through Mailpit's HTTP API. */
public class MailpitClient {

    private static final Pattern CODE = Pattern.compile("\\b(\\d{6})\\b");

    private final RestClient http;

    public MailpitClient(String baseUrl) {
        this.http = RestClient.create(baseUrl);
    }

    /** Waits for the newest message to {@code to} whose subject contains {@code subjectPart}. */
    public JsonNode latest(String to, String subjectPart) {
        return await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(100))
                .until(() -> find(to, subjectPart), Optional::isPresent).orElseThrow();
    }

    /** Body text of the newest matching message. */
    public String latestText(String to, String subjectPart) {
        String id = latest(to, subjectPart).get("ID").asString();
        return http.get().uri("/api/v1/message/{id}", id).retrieve().body(JsonNode.class).get("Text").asString();
    }

    /** HTML body of the newest matching message. */
    public String latestHtml(String to, String subjectPart) {
        String id = latest(to, subjectPart).get("ID").asString();
        return http.get().uri("/api/v1/message/{id}", id).retrieve().body(JsonNode.class).get("HTML").asString();
    }

    /** The 6-digit code in the newest OTP email to this address. */
    public String latestEmailCode(String email) {
        return extractCode(latest(email, "is your Kova code").get("Subject").asString());
    }

    /** How many emails to this address have this text in the subject. */
    public int count(String to, String subjectPart) {
        JsonNode result = http.get().uri(b -> b.path("/api/v1/search")
                        .queryParam("query", "to:\"" + to + "\" subject:\"" + subjectPart + "\"").build())
                .retrieve().body(JsonNode.class);
        return result.get("messages").size();
    }

    public int count(String to) {
        JsonNode result = http.get().uri(b -> b.path("/api/v1/search").queryParam("query", "to:\"" + to + "\"").build())
                .retrieve().body(JsonNode.class);
        return result.get("messages").size();
    }

    private Optional<JsonNode> find(String to, String subjectPart) {
        JsonNode result = http.get().uri(b -> b.path("/api/v1/search").queryParam("query", "to:\"" + to + "\"").build())
                .retrieve().body(JsonNode.class);
        for (JsonNode message : result.get("messages")) { // newest first
            if (message.get("Subject").asString().contains(subjectPart)) {
                return Optional.of(message);
            }
        }
        return Optional.empty();
    }

    private static String extractCode(String text) {
        Matcher m = CODE.matcher(text);
        if (!m.find()) {
            throw new AssertionError("No 6-digit code in: " + text);
        }
        return m.group(1);
    }
}
