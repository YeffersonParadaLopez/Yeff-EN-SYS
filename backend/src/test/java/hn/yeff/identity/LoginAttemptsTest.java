package hn.yeff.identity;

import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class LoginAttemptsTest {
    @Test
    void throttleIsTemporaryAndScopedToOneAddressAndUser() {
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenReturn(Instant.EPOCH);
        LoginAttempts attempts = new LoginAttempts(clock);
        for (int i = 0; i < 8; i++) attempts.reserve("127.0.0.1", "alumno");
        assertThatThrownBy(() -> attempts.reserve("127.0.0.1", "alumno"))
            .isInstanceOf(ResponseStatusException.class).hasMessageContaining("429");
        attempts.reserve("127.0.0.1", "profesor");
        attempts.reserve("127.0.0.2", "alumno");
        when(clock.instant()).thenReturn(Instant.EPOCH.plusSeconds(300));
        attempts.reserve("127.0.0.1", "alumno");
    }
}
