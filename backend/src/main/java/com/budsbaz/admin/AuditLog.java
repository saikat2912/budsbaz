package com.budsbaz.admin;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Append-only record of every admin action. Nothing in the app deletes from it. */
@Service
public class AuditLog {

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    AuditLog(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public record Entry(long id, OffsetDateTime at, String admin, String action, String targetType,
                        String targetId, String reason, String details) {
    }

    void record(UUID adminId, String action, String targetType, String targetId, String reason, Map<String, ?> details) {
        jdbc.sql("""
                        insert into audit_log (admin_user_id, action, target_type, target_id, reason, details)
                        values (:admin, :action, :type, :target, :reason, cast(:details as jsonb))
                        """)
                .param("admin", adminId)
                .param("action", action)
                .param("type", targetType)
                .param("target", targetId)
                .param("reason", reason)
                .param("details", toJson(details))
                .update();
    }

    List<Entry> latest(int limit) {
        return jdbc.sql("""
                        select l.id, l.created_at, coalesce(a.username, '—') as admin, l.action, l.target_type,
                               l.target_id, l.reason, l.details::text as details
                        from audit_log l left join admin_users a on a.id = l.admin_user_id
                        order by l.id desc limit :limit
                        """)
                .param("limit", limit)
                .query((rs, n) -> new Entry(rs.getLong("id"), rs.getObject("created_at", OffsetDateTime.class),
                        rs.getString("admin"), rs.getString("action"), rs.getString("target_type"),
                        rs.getString("target_id"), rs.getString("reason"), rs.getString("details")))
                .list();
    }

    private String toJson(Map<String, ?> details) {
        try {
            return json.writeValueAsString(details == null ? Map.of() : details);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }
}
