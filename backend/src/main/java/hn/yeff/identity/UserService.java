package hn.yeff.identity;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService implements UserDetailsService {
    static final String TEACHER_LOGIN = "profesor";
    private static final Pattern USERNAME = Pattern.compile("[a-zA-Z0-9._-]{3,40}");

    private final JdbcTemplate db;
    private final PasswordEncoder passwords;
    private final AccessLog log;

    UserService(JdbcTemplate db, PasswordEncoder passwords, AccessLog log) {
        this.log = log;
        this.db = db;
        this.passwords = passwords;
    }

    static String normalized(String username) {
        return username.strip().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public long createStudent(String username, String displayName, String password) {
        if (username == null || !USERNAME.matcher(username.strip()).matches()) {
            throw invalid("Usá de 3 a 40 letras sin tildes, números, puntos, guiones o guiones bajos.");
        }
        if (displayName == null || displayName.isBlank() || displayName.strip().length() > 80
                || displayName.chars().anyMatch(Character::isISOControl)) {
            throw invalid("Ingresá un nombre de hasta 80 caracteres.");
        }
        return create(normalized(username), displayName.strip(), password, "STUDENT");
    }

    @Transactional
    public void initializeTeacher(String initialPassword) {
        if (db.queryForObject("SELECT COUNT(*) FROM app_user WHERE username = ?", Integer.class, TEACHER_LOGIN) == 0) {
            if (!validPassword(initialPassword)) {
                throw new IllegalStateException(
                    "Para el primer inicio definí YEFF_ADMIN_PASSWORD con una contraseña de 12 a 128 caracteres.");
            }
            create(TEACHER_LOGIN, "Profesor", initialPassword, "TEACHER");
        }
    }

    private long create(String username, String displayName, String password, String role) {
        if (!validPassword(password)) {
            throw invalid("La contraseña debe tener entre 12 y 128 caracteres.");
        }
        try {
            db.update("INSERT INTO app_user (username, display_name, password_hash, role) VALUES (?, ?, ?, ?)",
                    username, displayName, passwords.encode(password), role);
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ese usuario ya existe.");
        }
        return idOf(username);
    }

    public long idOf(String username) {
        return db.queryForObject("SELECT id FROM app_user WHERE username = ?", Long.class, normalized(username));
    }

    @Override
    public Account loadUserByUsername(String username) {
        return db.query("""
                SELECT id, username, display_name, role, enabled, password_hash, credential_version
                FROM app_user WHERE username = ?
                """, (row, index) -> new Account(
                    row.getLong("id"), row.getString("username"), row.getString("display_name"), row.getString("role"),
                    row.getInt("enabled") == 1, row.getString("password_hash"), row.getLong("credential_version")
                ), normalized(username)).stream().findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("Credenciales incorrectas."));
    }

    boolean isCurrent(Account account, String browserDigest) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM app_user u
                WHERE u.id = ? AND u.enabled = 1 AND u.role = ? AND u.credential_version = ?
                  AND (u.role = 'TEACHER' OR u.device_required = 0 OR EXISTS (
                       SELECT 1 FROM browser_access d WHERE d.approved_for = u.id
                        AND d.token_digest = ? AND d.expires_at > CURRENT_TIMESTAMP))
                """, Integer.class, account.id, account.role, account.version, browserDigest) == 1;
    }

    @Transactional
    public void changePassword(String username, String currentPassword, String newPassword) {
        Account account = loadUserByUsername(username);
        if (!passwords.matches(currentPassword, account.getPassword())) {
            throw invalid("La contraseña actual es incorrecta.");
        }
        if (!validPassword(newPassword) || currentPassword.equals(newPassword)) {
            throw invalid("Elegí una contraseña distinta de 12 a 128 caracteres.");
        }
        int changed = db.update("""
                UPDATE app_user SET password_hash = ?, credential_version = credential_version + 1
                WHERE username = ? AND enabled = 1 AND credential_version = ?
                """, passwords.encode(newPassword), account.getUsername(), account.version);
        if (changed != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cuenta cambió. Volvé a iniciar sesión.");
        }
        db.update("DELETE FROM browser_access WHERE student_id = ? AND approved_for IS NULL", account.id);
        log.record(account.id, account.id, "CHANGE_PASSWORD");
    }

    static boolean validPassword(String password) {
        return password != null && !password.isBlank() && password.length() >= 12 && password.length() <= 128;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    // Spring borra el hash después de autenticar. La versión permite revocar las sesiones anteriores.
    static final class Account extends User {
        final long id;
        final String displayName;
        final String role;
        final long version;

        Account(long id, String username, String displayName, String role, boolean enabled, String hash, long version) {
            super(username, hash, enabled, true, true, true, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
            this.id = id;
            this.displayName = displayName;
            this.role = role;
            this.version = version;
        }
    }
}
