package hn.yeff.identity;

import java.util.Map;

import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
final class ReadinessController {
    static final String PATH = "/api/health/ready";
    private final ApplicationAvailability availability;
    private final JdbcTemplate db;

    ReadinessController(ApplicationAvailability availability, JdbcTemplate db) {
        this.availability = availability;
        this.db = db;
    }

    @GetMapping(PATH)
    ResponseEntity<Map<String, String>> ready() {
        if (availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC) {
            try {
                Integer teachers = db.queryForObject("""
                        SELECT COUNT(*) FROM app_user
                        WHERE username = ? AND role = 'TEACHER' AND enabled = 1
                        """, Integer.class, UserService.TEACHER_LOGIN);
                if (Integer.valueOf(1).equals(teachers)) return ResponseEntity.ok(Map.of("status", "UP"));
            } catch (DataAccessException ignored) {
                // La sonda pública devuelve la misma respuesta para cualquier fallo de la base.
            }
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("status", "DOWN"));
    }
}
