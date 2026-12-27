package hn.yeff.identity;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
class BrowserAuthorization {
    // Nunca serializar este resultado. La clave solo se entrega en Set-Cookie.
    record Pending(String code, String key) {}
    private record State(boolean approved, String code) {}

    private final JdbcTemplate db;
    private final AccessLog events;

    BrowserAuthorization(JdbcTemplate db, AccessLog events) {
        this.db = db;
        this.events = events;
    }

    /** La sesión se crea únicamente si la verificación devuelve null. */
    @Transactional
    Pending verify(UserService.Account account, String digest, String label) {
        long user = account.id;
        int restricted = db.queryForList("""
                SELECT device_required FROM app_user
                 WHERE id = ? AND credential_version = ? AND enabled = 1 FOR UPDATE
                """, Integer.class, user, account.version).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(UNAUTHORIZED, "La cuenta cambió. Volvé a ingresar."));

        if (restricted == 1 && account.role.equals("STUDENT")) {
            db.update("DELETE FROM browser_access WHERE student_id = ? AND expires_at <= CURRENT_TIMESTAMP", user);
            var device = db.query("""
                    SELECT approved_for, confirmation FROM browser_access
                     WHERE student_id = ? AND token_digest = ?
                    """, (rs, i) -> new State(rs.getObject(1) != null, rs.getString(2)), user, digest)
                    .stream().findFirst();
            if (device.isEmpty()) {
                if (label == null || label.isBlank() || label.chars().anyMatch(Character::isISOControl)) {
                    throw new ResponseStatusException(PRECONDITION_REQUIRED,
                            "Este navegador necesita autorización. Poné un nombre para reconocerlo.");
                }
                int waiting = db.queryForObject("""
                        SELECT COUNT(*) FROM browser_access WHERE student_id = ? AND approved_for IS NULL
                        """, Integer.class, user);
                if (waiting >= 3) throw new ResponseStatusException(TOO_MANY_REQUESTS,
                        "Hay tres solicitudes pendientes. Pedile a tu profesor que las revise.");
                String key = BrowserKey.generate(32);
                String code = BrowserKey.generate(4).toUpperCase(Locale.ROOT);
                db.update("""
                        INSERT INTO browser_access(student_id, device_name, confirmation, token_digest, expires_at)
                        VALUES (?, ?, ?, ?, ?)
                        """, user, label.strip(), code, BrowserKey.digest(key), OffsetDateTime.now(ZoneOffset.UTC).plusDays(1));
                events.record(user, user, "REQUEST");
                return new Pending(code, key);
            }
            if (!device.get().approved) return new Pending(device.get().code, null);
        }
        events.record(user, user, "LOGIN");
        return null;
    }
}
