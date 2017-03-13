package sms.repo;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** Append only: the app has no statement that changes or removes an audit row. */
public final class AuditRepo {
    private static final int DETAIL_LIMIT = 500;

    public record Entry(LocalDateTime atUtc, String username, String action, String entity, Long entityId,
            String outcome, String detail) {
    }

    private AuditRepo() {
    }

    public static List<Entry> newest(Connection c, int limit, long offset) throws SQLException {
        return Sql.list(c, r -> new Entry(r.getObject(1, LocalDateTime.class), r.getString(2), r.getString(3),
                        r.getString(4), r.getObject(5, Long.class), r.getString(6), r.getString(7)),
                "SELECT a.at_utc, u.username, a.action, a.entity, a.entity_id, a.outcome, a.detail"
                        + " FROM audit_log a LEFT JOIN app_user u ON u.id = a.actor_id"
                        + " ORDER BY a.id DESC LIMIT ? OFFSET ?",
                limit, offset);
    }

    public static void insert(Connection c, Long actorId, String action, String entity, Long entityId,
            String outcome, String detail) throws SQLException {
        Sql.update(c, "INSERT INTO audit_log (at_utc, actor_id, action, entity, entity_id, outcome, detail)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                LocalDateTime.now(ZoneOffset.UTC), actorId, action, entity, entityId, outcome,
                detail.length() > DETAIL_LIMIT ? detail.substring(0, DETAIL_LIMIT) : detail);
    }
}
