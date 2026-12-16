package com.kova.shared.messaging;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The JSON body of every message on {@code kova.events}.
 * <pre>
 * { "eventId": "0193…", "type": "order.paid", "version": 1,
 *   "occurredAt": "2026-12-15T10:00:00Z", "payload": { … } }
 * </pre>
 * {@code type} is also the RabbitMQ routing key. {@code version} lets a payload shape change
 * without breaking consumers that still read the old one.
 */
public record EventEnvelope(UUID eventId, String type, int version, Instant occurredAt, JsonNode payload) {

    public <T> T payloadAs(Class<T> type, ObjectMapper mapper) {
        return mapper.treeToValue(payload, type);
    }
}
