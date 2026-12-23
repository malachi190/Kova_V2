package com.kova.reviews.infrastructure;

import com.kova.reviews.domain.PersonReportReason;
import com.kova.reviews.domain.ReportContext;
import com.kova.shared.id.UuidV7;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Reports people make about each other. */
@Component
public class PersonReports {

    public record Report(UUID id, UUID subjectId, ReportContext context, UUID contextId, PersonReportReason reason,
                         @Nullable String note, String status, Instant createdAt) {
    }

    private final JdbcClient jdbc;

    PersonReports(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void add(UUID subject, UUID reporter, ReportContext context, UUID contextId, PersonReportReason reason,
                    @Nullable String note, Instant now) {
        jdbc.sql("""
                        INSERT INTO user_reports (id, subject_id, reporter_id, context, context_id, reason, note, created_at)
                        VALUES (:id, :subject, :reporter, :context, :contextId, :reason, :note, :now)
                        ON CONFLICT (subject_id, reporter_id, context, context_id) WHERE status = 'OPEN' DO NOTHING
                        """)
                .param("id", UuidV7.generate()).param("subject", subject).param("reporter", reporter)
                .param("context", context.name()).param("contextId", contextId).param("reason", reason.name())
                .param("note", note).param("now", ReviewStore.utc(now)).update();
    }

    /** Kova's own flag; does nothing while an earlier one is still open. */
    public void flag(UUID subject, UUID orderId, String note, Instant now) {
        jdbc.sql("""
                        INSERT INTO user_reports (id, subject_id, context, context_id, reason, note, created_at)
                        VALUES (:id, :subject, 'ORDER', :order, 'LOST_DISPUTES', :note, :now)
                        ON CONFLICT (subject_id) WHERE status = 'OPEN' AND reporter_id IS NULL DO NOTHING
                        """)
                .param("id", UuidV7.generate()).param("subject", subject).param("order", orderId).param("note", note)
                .param("now", ReviewStore.utc(now)).update();
    }

    /** People with open reports, the longest-waiting first. */
    public List<UUID> waiting(int limit) {
        return jdbc.sql("SELECT subject_id FROM user_reports WHERE status = 'OPEN' GROUP BY subject_id ORDER BY min(created_at), subject_id LIMIT :limit")
                .param("limit", limit).query(UUID.class).list();
    }

    /** Every report about these people, latest first: earlier dismissed ones matter too. */
    public List<Report> about(Collection<UUID> subjects) {
        if (subjects.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT * FROM user_reports WHERE subject_id IN (:ids) ORDER BY created_at DESC, id DESC LIMIT 1000")
                .param("ids", subjects)
                .query((rs, n) -> new Report(rs.getObject("id", UUID.class), rs.getObject("subject_id", UUID.class),
                        ReportContext.valueOf(rs.getString("context")), rs.getObject("context_id", UUID.class),
                        PersonReportReason.valueOf(rs.getString("reason")), rs.getString("note"), rs.getString("status"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /** Closes the open reports about this person. @return how many */
    public int close(UUID subject, boolean upheld, UUID adminId, Instant now) {
        return jdbc.sql("""
                        UPDATE user_reports SET status = :status, resolved_at = :now, resolved_by = :admin
                        WHERE subject_id = :subject AND status = 'OPEN'
                        """)
                .param("status", upheld ? "UPHELD" : "DISMISSED").param("now", ReviewStore.utc(now)).param("admin", adminId)
                .param("subject", subject).update();
    }
}
