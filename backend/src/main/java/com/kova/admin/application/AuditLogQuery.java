package com.kova.admin.application;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the audit log newest first with <b>cursor pagination</b>: the client passes the id of the last
 * row it has, and gets the rows after it. Unlike page numbers this stays correct while new rows arrive,
 * and stays fast deep into the log (an index seek, not OFFSET scanning).
 */
@Service
public class AuditLogQuery {

    public record AuditEntry(UUID id, Instant occurredAt, String action, @Nullable UUID actorId, String targetType,
                             String targetId, @Nullable JsonNode before, @Nullable JsonNode after,
                             @Nullable String ip, @Nullable String requestId) {
    }

    public record Page(List<AuditEntry> items, @Nullable UUID nextCursor) {
    }

    private final JdbcClient jdbc;
    private final JsonMapper mapper;

    public AuditLogQuery(JdbcClient jdbc, JsonMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Page page(@Nullable UUID cursor, @Nullable String targetType, @Nullable String targetId, int limit) {
        int size = Math.clamp(limit, 1, 100);
        List<AuditEntry> rows = jdbc.sql("""
                        SELECT id, occurred_at, action, actor_id, target_type, target_id, before, after, ip, request_id
                        FROM audit_log a
                        WHERE (CAST(:targetType AS text) IS NULL OR target_type = :targetType)
                          AND (CAST(:targetId AS text) IS NULL OR target_id = :targetId)
                          AND (CAST(:cursor AS uuid) IS NULL
                               OR (a.occurred_at, a.id) < (SELECT occurred_at, id FROM audit_log WHERE id = :cursor))
                        ORDER BY occurred_at DESC, id DESC
                        LIMIT :limit
                        """)
                .param("targetType", targetType)
                .param("targetId", targetId)
                .param("cursor", cursor)
                .param("limit", size + 1)
                .query((rs, i) -> new AuditEntry(
                        rs.getObject("id", UUID.class),
                        rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                        rs.getString("action"),
                        rs.getObject("actor_id", UUID.class),
                        rs.getString("target_type"),
                        rs.getString("target_id"),
                        parse(rs.getString("before")),
                        parse(rs.getString("after")),
                        rs.getString("ip"),
                        rs.getString("request_id")))
                .list();
        boolean more = rows.size() > size;
        List<AuditEntry> items = more ? rows.subList(0, size) : rows;
        return new Page(items, more ? items.getLast().id() : null);
    }

    private @Nullable JsonNode parse(@Nullable String json) {
        return json == null ? null : mapper.readTree(json);
    }
}
