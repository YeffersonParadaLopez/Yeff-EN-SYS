package hn.yeff.identity;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

// Límite local para una instancia. Reservar antes de validar también cuenta intentos simultáneos.
@Component
class LoginAttempts {
    private static final int MAX_KEYS = 4096;
    private static final int MAX_ATTEMPTS = 8;
    private static final Duration WINDOW = Duration.ofMinutes(5);

    private record Key(String ip, String username) {}
    private record Counter(Instant until, int count) {}

    private final LinkedHashMap<Key, Counter> attempts = new LinkedHashMap<>();
    private final Clock clock;

    LoginAttempts() {
        this(Clock.systemUTC());
    }

    LoginAttempts(Clock clock) {
        this.clock = clock;
    }

    synchronized void reserve(String ip, String username) {
        var key = new Key(ip, username);
        var now = clock.instant();
        var current = attempts.get(key);
        if (current == null || !now.isBefore(current.until)) {
            if (current == null && attempts.size() >= MAX_KEYS) attempts.pollFirstEntry();
            current = new Counter(now.plus(WINDOW), 0);
        }
        if (current.count >= MAX_ATTEMPTS) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Demasiados intentos. Volvé a probar en cinco minutos.");
        }
        attempts.put(key, new Counter(current.until, current.count + 1));
    }

    synchronized void clear(String ip, String username) {
        attempts.remove(new Key(ip, username));
    }
}
