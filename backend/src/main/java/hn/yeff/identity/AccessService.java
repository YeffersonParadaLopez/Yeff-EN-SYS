package hn.yeff.identity;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
@Transactional(readOnly = true)
class AccessService {
    enum Action { SUSPEND, REACTIVATE, RESET_PASSWORD, CLOSE_SESSIONS, ENABLE_CONTROL, DISABLE_CONTROL,
                  APPROVE, REJECT, REVOKE }
    record Change(@NotNull Action action, Long deviceId, @Size(max = 128) String newPassword) {}
    record Browser(long id, String name, String code, boolean approved, OffsetDateTime requestedAt,
                   OffsetDateTime expiresAt) {}
    record Entry(long id, String displayName, String username, boolean enabled, boolean restricted,
                 List<Browser> devices) {}

    private final JdbcTemplate db;
    private final AccessLog log;
    private final UserService users;
    private final PasswordEncoder passwords;

    AccessService(JdbcTemplate db, AccessLog log, UserService users, PasswordEncoder passwords) {
        this.db = db;
        this.log = log;
        this.users = users;
        this.passwords = passwords;
    }

    // La cuenta es global. Si en el futuro la comparten varios profesores, hace falta un propietario explícito.
    private static final String OWNER = """
            FROM app_user u WHERE u.role = 'STUDENT'
            AND EXISTS (SELECT 1 FROM enrollment e JOIN academy_group g ON e.group_id = g.id
                        WHERE e.student_id = u.id AND g.id = ? AND g.teacher_id = ?)
            AND NOT EXISTS (SELECT 1 FROM enrollment e JOIN academy_group g ON e.group_id = g.id
                            WHERE e.student_id = u.id AND g.teacher_id <> ?)
            """;

    List<Entry> roster(String teacher, long group) {
        long actor = users.idOf(teacher);
        if (db.queryForObject("SELECT COUNT(*) FROM academy_group WHERE id = ? AND teacher_id = ?",
                Integer.class, group, actor) == 0) throw missing();
        var entries = new LinkedHashMap<Long, Entry>();
        db.query("SELECT u.id, u.display_name, u.username, u.enabled, u.device_required " + OWNER
                + " ORDER BY u.display_name, u.id", rs -> {
            long id = rs.getLong(1);
            entries.put(id, new Entry(id, rs.getString(2), rs.getString(3),
                rs.getInt(4) == 1, rs.getInt(5) == 1, new ArrayList<>()));
        }, group, actor, actor);
        db.query("""
                SELECT d.student_id, d.id, d.device_name, d.confirmation, d.approved_for, d.requested_at, d.expires_at
                  FROM browser_access d JOIN enrollment e ON e.student_id = d.student_id
                 WHERE e.group_id = ? AND d.expires_at > CURRENT_TIMESTAMP ORDER BY d.requested_at DESC
                """, rs -> {
            var entry = entries.get(rs.getLong(1));
            if (entry != null) entry.devices().add(new Browser(rs.getLong(2), rs.getString(3), rs.getString(4),
                    rs.getObject(5) != null, rs.getObject(6, OffsetDateTime.class), rs.getObject(7, OffsetDateTime.class)));
        }, group);
        return List.copyOf(entries.values());
    }

    List<AccessLog.Event> history(String teacher, long group, long id) {
        long actor = users.idOf(teacher);
        if (db.queryForObject("SELECT COUNT(*) " + OWNER + " AND u.id = ?",
                Integer.class, group, actor, actor, id) == 0) throw missing();
        return log.recent(id);
    }

    @Transactional
    void change(String teacher, long group, long id, Change change) {
        long actor = users.idOf(teacher);
        var account = db.queryForList("SELECT u.enabled " + OWNER + " AND u.id = ? FOR UPDATE",
                Integer.class, group, actor, actor, id).stream().findFirst().orElseThrow(AccessService::missing);
        switch (change.action) {
            case SUSPEND, REACTIVATE -> {
                int enabled = change.action == Action.REACTIVATE ? 1 : 0;
                if (enabled == account) throw stale();
                db.update("UPDATE app_user SET enabled = ? WHERE id = ?", enabled, id);
                if (enabled == 0) db.update("DELETE FROM browser_access WHERE student_id = ? AND approved_for IS NULL", id);
            }
            case RESET_PASSWORD -> {
                if (!UserService.validPassword(change.newPassword)) {
                    throw new ResponseStatusException(BAD_REQUEST, "Usá una contraseña de 12 a 128 caracteres.");
                }
                db.update("UPDATE app_user SET password_hash = ? WHERE id = ?", passwords.encode(change.newPassword), id);
                db.update("DELETE FROM browser_access WHERE student_id = ?", id);
            }
            case ENABLE_CONTROL, DISABLE_CONTROL -> {
                int value = change.action == Action.ENABLE_CONTROL ? 1 : 0;
                if (db.update("UPDATE app_user SET device_required = ? WHERE id = ? AND device_required <> ?",
                        value, id, value) == 0) throw stale();
                db.update("DELETE FROM browser_access WHERE student_id = ?", id);
            }
            case APPROVE -> {
                if (account == 0) throw stale();
                db.update("DELETE FROM browser_access WHERE student_id = ? AND id <> ?", id, change.deviceId);
                // La aprobación reemplaza cualquier navegador anterior. Un conflicto revierte también el DELETE.
                var request = db.query("""
                        SELECT requested_at FROM browser_access WHERE id = ? AND student_id = ?
                          AND approved_for IS NULL AND expires_at > CURRENT_TIMESTAMP
                        """, (rs, n) -> rs.getObject(1, OffsetDateTime.class), change.deviceId, id)
                        .stream().findFirst().orElseThrow(AccessService::stale);
                db.update("UPDATE browser_access SET approved_for = ?, expires_at = ? WHERE id = ? AND student_id = ?",
                        id, request.plus(BrowserKey.LIFETIME), change.deviceId, id);
            }
            case REJECT, REVOKE -> {
                String state = change.action == Action.REVOKE ? "IS NOT NULL" : "IS NULL";
                int removed = db.update("DELETE FROM browser_access WHERE student_id = ? AND id = ? AND approved_for "
                        + state, id, change.deviceId);
                if (removed == 0) throw stale();
            }
            case CLOSE_SESSIONS -> { /* La versión se incrementa a continuación. */ }
        }
        if (change.action != Action.REJECT) {
            db.update("UPDATE app_user SET credential_version = credential_version + 1 WHERE id = ?", id);
        }
        log.record(id, actor, change.action.name());
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND, "No se encontró la cuenta o la clase.");
    }

    private static ResponseStatusException stale() {
        return new ResponseStatusException(CONFLICT, "La cuenta o solicitud cambió. Actualizá la lista de accesos.");
    }
}
