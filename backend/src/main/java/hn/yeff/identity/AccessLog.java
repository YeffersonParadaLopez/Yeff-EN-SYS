package hn.yeff.identity;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class AccessLog {
    record Event(String operation, String actor, OffsetDateTime at) {}

    private final JdbcTemplate db;

    AccessLog(JdbcTemplate db) {
        this.db = db;
    }

    void record(long subject, long actor, String event) {
        db.update("INSERT INTO access_event(subject_id, actor_id, operation) VALUES (?, ?, ?)", subject, actor, event);
    }

    void failedLogin(String username) {
        // No guardar el texto enviado ante nombres inexistentes o con errores de tipeo.
        db.update("""
                INSERT INTO access_event(subject_id, operation)
                SELECT id, 'LOGIN_FAILED' FROM app_user WHERE username = ?
                """, username);
    }

    List<Event> recent(long subject) {
        return db.query("""
                SELECT e.operation, u.username, e.created_at FROM access_event e
                  LEFT JOIN app_user u ON u.id = e.actor_id
                 WHERE e.subject_id = ? ORDER BY e.created_at DESC, e.id DESC FETCH FIRST 30 ROWS ONLY
                """, (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getObject(3, OffsetDateTime.class)),
                subject);
    }
}
